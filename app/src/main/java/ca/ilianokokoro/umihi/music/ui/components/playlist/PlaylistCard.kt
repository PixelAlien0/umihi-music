package ca.ilianokokoro.umihi.music.ui.components.playlist

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.ui.components.SquareImage
import ca.ilianokokoro.umihi.music.ui.icons.history
import ca.ilianokokoro.umihi.music.ui.icons.more_vert

@Composable
fun PlaylistCard(
    playlistInfo: PlaylistInfo,
    onClicked: () -> Unit,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onHide: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRemoveFromLibrary: () -> Unit = {},
) {
    val showDetails = !playlistInfo.isDownloadedPlaylist && !playlistInfo.isHistoryPlaylist
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.medium)
                .combinedClickable(
                    onClick = onClicked,
                    onLongClick = {
                        if (showDetails) {
                            expanded = true
                        }
                    }
                ),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(12.dp)
                    .fillMaxSize()
            ) {
                if (playlistInfo.isDownloadedPlaylist) {
                    OfflineThumbnail()
                } else if (playlistInfo.isHistoryPlaylist) {
                    OfflineThumbnail(icon = history)
                } else {
                    SquareImage(
                        uri = playlistInfo.coverPath ?: playlistInfo.coverHref,
                        contentDescription = stringResource(R.string.playlist_cover)
                    )
                }

                Text(
                    text = playlistInfo.title,
                    modifier = Modifier.padding(top = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                PlaylistSubtitle(playlistInfo)

            }
        }

        if (showDetails) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                FilledIconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.size(32.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = more_vert,
                        contentDescription = stringResource(R.string.actions),
                        modifier = Modifier.size(18.dp)
                    )
                }

                PlaylistActionsMenu(
                    playlistInfo = playlistInfo,
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onHide = onHide,
                    onDelete = onDelete,
                    onRemoveFromLibrary = onRemoveFromLibrary,
                )
            }
        }
    }


}
