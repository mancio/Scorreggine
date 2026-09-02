package com.mancio.scorreggine

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 3

private val buttonPalette = listOf(
    Color(0xFFE53935), Color(0xFFD81B60), Color(0xFF8E24AA), Color(0xFF5E35B1),
    Color(0xFF3949AB), Color(0xFF1E88E5), Color(0xFF039BE5), Color(0xFF00ACC1),
    Color(0xFF00897B), Color(0xFF43A047), Color(0xFF7CB342), Color(0xFFC0CA33),
    Color(0xFFFDD835), Color(0xFFFFB300), Color(0xFFFB8C00), Color(0xFFF4511E),
    Color(0xFF6D4C41), Color(0xFF546E7A)
)

private class FartAction(val label: String, val onClick: () -> Unit)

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
    val activity = context as? Activity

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

    val actions = buildList {
        add(FartAction("Random Fart") { player.playRandom() })
        farts.forEach { fart -> add(FartAction(fart.name) { player.play(fart) }) }
        add(FartAction("Armageddon") {
            scope.launch {
                repeat(50) {
                    player.playRandom()
                    delay(500)
                }
            }
        })
        add(FartAction("Stop farting") { showStopDialog = true })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Fart for fun",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Text(
            text = "\uD83D\uDCA9 Click a button and listen a fart \uD83D\uDCA9",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Image(
            painter = painterResource(R.drawable.poop),
            contentDescription = "Poop",
            modifier = Modifier
                .padding(vertical = 4.dp)
                .size(72.dp)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            actions.chunked(COLUMNS).forEachIndexed { rowIndex, rowActions ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowActions.forEachIndexed { columnIndex, action ->
                        val position = rowIndex * COLUMNS + columnIndex
                        FartButton(
                            text = action.label,
                            color = colorOf(action.label, position),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            shuffleColor(action.label, position)
                            action.onClick()
                        }
                    }
                    repeat(COLUMNS - rowActions.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        val exitPosition = actions.size
        FartButton(
            text = "EXIT",
            color = colorOf("EXIT", exitPosition),
            modifier = Modifier.fillMaxWidth(0.5f)
        ) {
            shuffleColor("EXIT", exitPosition)
            showExitDialog = true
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
private fun FartButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = contentColorFor(color)
        )
    ) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            fontSize = 12.sp,
            lineHeight = 14.sp
        )
    }
}
