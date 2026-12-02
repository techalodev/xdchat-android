@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package xdchat.core.ui

import androidx.core.net.toUri

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage

/** [model] is a URL, File, or ByteArray (images) / URL or file Uri string (video). [author] signs the saved copy. */
data class ViewerItem(val model: Any?, val isVideo: Boolean, val author: String? = null)

/** Saves a viewed photo/video to the gallery; provided by the app so every viewer has a Save button. */
val LocalMediaSaver = androidx.compose.runtime.staticCompositionLocalOf<((ViewerItem) -> Unit)?> { null }

@Composable
fun MediaViewer(items: List<ViewerItem>, start: Int, onSave: ((Int) -> Unit)? = null, onDismiss: () -> Unit) {
    val saver = LocalMediaSaver.current
    @Suppress("NAME_SHADOWING")
    val onSave = onSave ?: saver?.let { s -> { i: Int -> items.getOrNull(i)?.takeIf { it.model != null }?.let(s) } }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val pager = rememberPagerState(initialPage = start) { items.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                val item = items[page]
                when {
                    item.model == null -> LoadingBox()
                    item.isVideo -> VideoPlayer(item.model.toString(), active = pager.currentPage == page)
                    else -> ZoomableImage(item.model)
                }
            }
            FilledTonalIconButton(
                onClick = onDismiss,
                modifier = Modifier.statusBarsPadding().padding(12.dp).align(Alignment.TopStart),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f)),
            ) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            if (onSave != null) {
                FilledTonalIconButton(
                    onClick = { onSave(pager.currentPage) },
                    modifier = Modifier.statusBarsPadding().padding(12.dp).align(Alignment.TopEnd),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f)),
                ) { Icon(androidx.compose.material.icons.Icons.Rounded.Download, "Save", tint = Color.White) }
            }
            if (items.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${items.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.statusBarsPadding().padding(24.dp).align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(model: Any) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            // a one-finger swipe at normal size goes to the pager (next photo); pinch, or any drag when zoomed in, is ours
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + event.calculatePan()
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@Composable
@android.annotation.SuppressLint("ModifierParameter") // a player fills its slot by default
fun VideoPlayer(uri: String, active: Boolean, modifier: Modifier = Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            setMediaItem(ExoItem.fromUri(uri.toUri()))
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    PauseInBackground(player) { active }
    player.playWhenReady = active
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player; setShowNextButton(false); setShowPreviousButton(false) } },
        modifier = modifier,
    )
}

/** Videos never play in the background (only music does): pause on ON_STOP, resume on ON_START if [shouldPlay]. */
@Composable
fun PauseInBackground(player: androidx.media3.common.Player, shouldPlay: () -> Boolean) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.pause()
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (shouldPlay()) player.play()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}