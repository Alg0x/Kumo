package com.kumo.player.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.kumo.player.data.model.VideoItem
import com.kumo.player.ui.theme.AmoledBlack
import com.kumo.player.ui.theme.KumoAccent
import com.kumo.player.ui.theme.KumoBorder
import com.kumo.player.ui.theme.KumoHudScrim
import com.kumo.player.ui.theme.KumoSurface
import com.kumo.player.ui.theme.KumoSurfaceElevated
import com.kumo.player.ui.theme.KumoTextPrimary
import com.kumo.player.ui.theme.KumoTextSecondary
import com.kumo.player.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoListScreen(
    bucketId: String,
    libraryViewModel: LibraryViewModel,
    onBack: () -> Unit,
    onVideoClick: (Int) -> Unit
) {
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val folder = uiState.folders.firstOrNull { it.bucketId == bucketId }
    val videos = folder?.videos.orEmpty()

    Scaffold(
        containerColor = AmoledBlack,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = folder?.name ?: "Videos",
                            style = MaterialTheme.typography.titleLarge,
                            color = KumoTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (videos.isNotEmpty()) {
                            Text(
                                text = if (videos.size == 1) "1 video" else "${videos.size} videos",
                                style = MaterialTheme.typography.labelMedium,
                                color = KumoTextSecondary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Volver",
                            tint = KumoTextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AmoledBlack
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AmoledBlack)
                .padding(innerPadding)
        ) {
            if (videos.isEmpty()) {
                Text(
                    text = "Esta carpeta no tiene videos disponibles.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KumoTextSecondary,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = videos,
                        key = { _, item -> item.id }
                    ) { index, video ->
                        VideoItemRow(
                            video = video,
                            onClick = { onVideoClick(index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoItemRow(
    video: VideoItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(KumoSurface)
            .border(1.dp, KumoBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 120.dp, height = 72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(KumoSurfaceElevated)
        ) {
            AsyncImage(
                model = video.contentUri,
                contentDescription = video.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = KumoTextPrimary.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(26.dp)
            )
            Text(
                text = video.formattedDuration,
                style = MaterialTheme.typography.labelSmall,
                color = KumoTextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(KumoHudScrim)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = KumoTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MetadataChip(text = video.resolutionLabel)
                MetadataChip(text = video.formattedSize)
            }
        }
    }
}

@Composable
private fun MetadataChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = KumoAccent,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(KumoSurfaceElevated)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
