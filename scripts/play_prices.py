#!/usr/bin/env python3
"""Create or update the two ad-removal products with the per-country prices in store/prices.json.

Prices listed by country are final, as buyers see them. Every other country gets its tier
(euro, before tax), which Google converts to the local currency, tax and price pattern.
"""
import argparse
from decimal import Decimal
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

from play_release import PACKAGE, request

ROOT = Path(__file__).resolve().parents[1]
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
FOREVER, MONTHLY, OPTION, PLAN = "remove_ads_forever", "remove_ads_monthly", "forever", "monthly"
LANGUAGES = {"it-IT": "it", "en-US": "", "pl-PL": "pl", "de-DE": "de", "fr-FR": "fr", "es-ES": "es",
             "pt-PT": "b+pt+PT", "sl": "sl"}


def load(path=ROOT / "store/prices.json"):
    data = json.loads(path.read_text(encoding="utf-8"))
    for country, price in data["prices"].items():
        if not re.fullmatch("[A-Z]{2}", country) or not re.fullmatch("[A-Z]{3}", price["currency"]):
            raise ValueError(f"Invalid country or currency: {country}")
    tiers = data["otherCountries"]
    listed = [c for t in tiers.values() for c in t["countries"]] + list(data["prices"])
    if len(listed) != len(set(listed)):
        raise ValueError("A country has more than one price")
    for price in [*data["prices"].values(), *tiers.values()]:
        if not 0 < Decimal(price["monthly"]) * 2 < Decimal(price["forever"]):
            raise ValueError(f"The permanent purchase must cost more than two months: {price}")
    return data


def money(currency, amount):
    value = Decimal(amount)
    units = int(value)
    return {"currencyCode": currency, "units": str(units), "nanos": int((value - units) * 10**9)}


def regional_prices(data, kind):
    """All regions Google sells in, plus the current region version."""
    result, version = {}, None
    tiers = data["otherCountries"]
    tier_of = {country: name for name, tier in tiers.items() for country in tier["countries"]}
    for name, tier in tiers.items():
        answer = request("POST", API + "/pricing:convertRegionPrices", {"price": money("EUR", tier[kind])})
        version = answer["regionVersion"]["version"]
        for country, converted in answer["convertedRegionPrices"].items():
            if tier_of.get(country, "low") == name:
                result[country] = converted["price"]
    for country, price in data["prices"].items():
        if country not in result:
            continue
        # A country that changed currency keeps Google's conversion instead of failing.
        if result[country]["currencyCode"] != price["currency"]:
            print(f"Warning: {country} now uses {result[country]['currencyCode']}; update store/prices.json")
            continue
        result[country] = money(price["currency"], price[kind])
    return result, version


def titles():
    found = {}
    for language, folder in LANGUAGES.items():
        path = ROOT / "app/src/main/res" / ("values-" + folder if folder else "values") / "strings.xml"
        strings = {x.get("name"): (x.text or "").strip('"') for x in ET.parse(path).getroot()}
        found[language] = strings["remove_ads"]
    return found


def apply(data):
    names = titles()
    prices, version = regional_prices(data, "forever")
    request("PATCH", f"{API}/onetimeproducts/{FOREVER}?allowMissing=true&updateMask=listings,purchaseOptions"
                     f"&regionsVersion.version={version}", {
        "packageName": PACKAGE, "productId": FOREVER,
        "listings": [{"languageCode": k, "title": v, "description": v} for k, v in names.items()],
        "purchaseOptions": [{
            "purchaseOptionId": OPTION, "buyOption": {"legacyCompatible": True},
            "regionalPricingAndAvailabilityConfigs": [
                {"regionCode": c, "price": p, "availability": "AVAILABLE"} for c, p in sorted(prices.items())],
        }],
    })
    request("POST", f"{API}/oneTimeProducts/{FOREVER}/purchaseOptions:batchUpdateStates", {"requests": [
        {"activatePurchaseOptionRequest": {"packageName": PACKAGE, "productId": FOREVER, "purchaseOptionId": OPTION}}]})
    print(f"{FOREVER}: {len(prices)} regions")

    prices, version = regional_prices(data, "monthly")
    request("PATCH", f"{API}/subscriptions/{MONTHLY}?allowMissing=true&updateMask=listings,basePlans"
                     f"&regionsVersion.version={version}", {
        "packageName": PACKAGE, "productId": MONTHLY,
        "listings": [{"languageCode": k, "title": v} for k, v in names.items()],
        "basePlans": [{
            "basePlanId": PLAN, "autoRenewingBasePlanType": {"billingPeriodDuration": "P1M", "legacyCompatible": True},
            "regionalConfigs": [
                {"regionCode": c, "price": p, "newSubscriberAvailability": True} for c, p in sorted(prices.items())],
        }],
    })
    request("POST", f"{API}/subscriptions/{MONTHLY}/basePlans/{PLAN}:activate", {})
    print(f"{MONTHLY}: {len(prices)} regions")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("check", "apply"))
    data = load()
    if parser.parse_args().mode == "apply":
        apply(data)
    else:
        for country, price in data["prices"].items():
            print(country, price["currency"], price["forever"], price["monthly"])


if __name__ == "__main__":
    main()
