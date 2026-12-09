package ca.ilianokokoro.umihi.music.ui.screens.player.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.managers.PlayerManager
import ca.ilianokokoro.umihi.music.models.lyrics.Lyrics
import ca.ilianokokoro.umihi.music.ui.icons.share
import ca.ilianokokoro.umihi.music.ui.icons.text_snippet
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun LyricsDisplay(
    lyrics: Lyrics,
    positionMs: () -> Long,
    onAdjustOffset: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lyrics.hasSynced) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(onClick = { onAdjustOffset(-500L) }) {
                        Text("-0.5s")
                    }
                    val offsetSec = lyrics.offsetMs / 1000.0
                    TextButton(onClick = { onAdjustOffset(0L) }) {
                        Text(String.format(Locale.ROOT, "%+.1fs", offsetSec))
                    }
                    TextButton(onClick = { onAdjustOffset(500L) }) {
                        Text("+0.5s")
                    }
                }
            } else {
                Row {}
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText("Lyrics", lyrics.toPlainText())
                        )
                        Toast.makeText(
                            context,
                            context.getString(R.string.lyrics_copied),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                ) {
                    Icon(
                        imageVector = text_snippet,
                        contentDescription = stringResource(R.string.copy_logs),
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, lyrics.toPlainText())
                        }
                        context.startActivity(
                            Intent.createChooser(intent, context.getString(R.string.share))
                        )
                    },
                ) {
                    Icon(
                        imageVector = share,
                        contentDescription = stringResource(R.string.share),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (!lyrics.hasSynced) {
            val plainLines = remember(lyrics) {
                lyrics.unsyncedLyrics.orEmpty().lines()
            }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                items(plainLines) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    )
                }
            }
            return
        }

        val listState = rememberLazyListState()
        val currentLineIndex by remember(lyrics) {
            derivedStateOf { lyrics.indexOfCurrentLine(positionMs()) }
        }
        val density = LocalDensity.current
        val scrollOffset = with(density) { 100.dp.toPx().roundToInt() }

        LaunchedEffect(currentLineIndex) {
            if (currentLineIndex >= 0) {
                listState.animateScrollToItem(
                    index = currentLineIndex,
                    scrollOffset = -scrollOffset
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            itemsIndexed(lyrics.displayLines) { index, line ->
                val isCurrent = index == currentLineIndex

                val (color, style) = if (isCurrent) {
                    MaterialTheme.colorScheme.onSurface to MaterialTheme.typography.headlineMediumEmphasized
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) to MaterialTheme.typography.headlineMedium
                }

                Text(
                    text = line.text,
                    style = style,
                    color = color,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            onClick = {
                                val targetMs = (line.timeMs - lyrics.offsetMs).coerceAtLeast(0L)
                                PlayerManager.currentController?.seekTo(targetMs)
                            }
                        )
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

