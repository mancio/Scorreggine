import contextlib
import io
import unittest
from unittest.mock import patch

import play_prices as prices


class PriceTests(unittest.TestCase):
    def test_file_is_consistent(self):
        data = prices.load()
        self.assertEqual(data["prices"]["PL"], {"currency": "PLN", "forever": "8.99", "monthly": "2.99"})
        self.assertEqual(len(set(prices.titles())), 8)

    def test_money(self):
        self.assertEqual(prices.money("EUR", "0.79"), {"currencyCode": "EUR", "units": "0", "nanos": 790000000})
        self.assertEqual(prices.money("JPY", "400"), {"currencyCode": "JPY", "units": "400", "nanos": 0})

    def test_apply_uses_listed_tier_and_converted_prices(self):
        sent = []
        def fake(method, url, data=None):
            sent.append((method, url, data))
            if "convertRegionPrices" in url:
                tier = data["price"]
                return {"regionVersion": {"version": "2025/03"}, "convertedRegionPrices": {
                    c: {"price": {**tier, "currencyCode": cur}} for c, cur in
                    {"IT": "EUR", "AE": "AED", "PK": "PKR", "TR": "USD"}.items()}}
            return {}
        with patch.object(prices, "request", side_effect=fake), contextlib.redirect_stdout(io.StringIO()) as out:
            prices.apply(prices.load())
        product = next(d for m, u, d in sent if m == "PATCH" and "onetimeproducts" in u)
        by_country = {x["regionCode"]: x["price"] for x in
                      product["purchaseOptions"][0]["regionalPricingAndAvailabilityConfigs"]}
        self.assertEqual(by_country["IT"], prices.money("EUR", "2.49"))
        self.assertEqual(by_country["AE"], prices.money("AED", "2.49"))
        self.assertEqual(by_country["PK"], prices.money("PKR", "0.99"))
        self.assertEqual(by_country["TR"]["currencyCode"], "USD")
        self.assertIn("TR now uses USD", out.getvalue())
        self.assertTrue(sent[-1][1].endswith("basePlans/monthly:activate"))


if __name__ == "__main__":
    unittest.main()
