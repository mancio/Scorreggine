package com.mancio.scorreggine

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val buttonPalette = listOf(
    Color(0xFFE53935), Color(0xFFD81B60), Color(0xFF8E24AA), Color(0xFF5E35B1),
    Color(0xFF3949AB), Color(0xFF1E88E5), Color(0xFF039BE5), Color(0xFF00ACC1),
    Color(0xFF00897B), Color(0xFF43A047), Color(0xFF7CB342), Color(0xFFC0CA33),
    Color(0xFFFDD835), Color(0xFFFFB300), Color(0xFFFB8C00), Color(0xFFF4511E),
    Color(0xFF6D4C41), Color(0xFF546E7A)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
                    FartScreen()
                }
            }
        }
    }
}

@Composable
fun FartScreen() {
    val context = LocalContext.current
    val player = remember { FartPlayer(context) }
    val scope = rememberCoroutineScope()
    var showStopDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? Activity

    // Hoisted so colors survive the lazy grid recycling items while scrolling.
    val colorIndices = remember { mutableStateMapOf<String, Int>() }

    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    fun colorOf(label: String, position: Int): Color =
        buttonPalette[colorIndices[label] ?: (position % buttonPalette.size)]

    fun shuffleColor(label: String, position: Int) {
        val current = colorIndices[label] ?: (position % buttonPalette.size)
        var next = current
        while (next == current) next = buttonPalette.indices.random()
        colorIndices[label] = next
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Fart for fun",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "\uD83D\uDCA9 Click a button and listen a fart \uD83D\uDCA9",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Image(
                    painter = painterResource(R.drawable.poop),
                    contentDescription = "Poop",
                    modifier = Modifier.size(140.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
            }
        }

        item {
            FartButton("Random Fart", colorOf("Random Fart", 0)) {
                shuffleColor("Random Fart", 0)
                player.playRandom()
            }
        }

        itemsIndexed(farts, key = { _, fart -> fart.name }) { index, fart ->
            FartButton(fart.name, colorOf(fart.name, index + 1)) {
                shuffleColor(fart.name, index + 1)
                player.play(fart)
            }
        }

        item {
            val position = farts.size + 1
            FartButton("Armageddon", colorOf("Armageddon", position)) {
                shuffleColor("Armageddon", position)
                scope.launch {
                    repeat(50) {
                        player.playRandom()
                        delay(500)
                    }
                }
            }
        }

        item {
            val position = farts.size + 2
            FartButton("Stop farting", colorOf("Stop farting", position)) {
                shuffleColor("Stop farting", position)
                showStopDialog = true
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
                val position = farts.size + 3
                Button(
                    onClick = {
                        shuffleColor("EXIT", position)
                        showExitDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorOf("EXIT", position),
                        contentColor = contentColorFor(colorOf("EXIT", position))
                    )
                ) {
                    Text(text = "EXIT")
                }
            }
        }
    }

    if (showStopDialog) {
        AlertDialog(
            onDismissRequest = { showStopDialog = false },
            text = { Text("ehehh you wish.....") },
            confirmButton = {
                TextButton(onClick = { showStopDialog = false }) { Text("OK") }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            text = { Text("no more farts?") },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    activity?.finishAffinity()
                }) { Text("Yes") }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) { Text("No") }
            }
        )
    }
}

private fun contentColorFor(background: Color): Color =
    if (background.luminance() > 0.5f) Color.Black else Color.White

@Composable
private fun FartButton(text: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = contentColorFor(color)
        )
    ) {
        Text(text = text, textAlign = TextAlign.Center)
    }
}
