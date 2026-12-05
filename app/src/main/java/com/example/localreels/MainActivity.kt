package com.example.localreels

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var adapter: VideoPagerAdapter
    private var player: ExoPlayer? = null
    private var videos: List<VideoItem> = emptyList()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadVideos()
            else showMessage("برای نمایش ویدیوها، اجازه دسترسی به ویدیوها لازمه.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        pager = ViewPager2(this).apply {
            orientation = ViewPager2.ORIENTATION_VERTICAL
            offscreenPageLimit = 1
        }
        setContentView(pager)
        checkPermissionAndLoad()
    }

    private fun requiredPermission(): String {
        return if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    }

    private fun checkPermissionAndLoad() {
        val permission = requiredPermission()
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            loadVideos()
        } else {
            permissionLauncher.launch(permission)
        }
    }

    private fun loadVideos() {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION
        )
        val found = mutableListOf<VideoItem>()
        val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        try {
            contentResolver.query(collection, projection, null, null, sort)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Video"
                    val duration = cursor.getLong(durationCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    found.add(VideoItem(uri, name, duration))
                }
            }
        } catch (_: Exception) {
            showMessage("خواندن ویدیوها با مشکل روبه‌رو شد.")
        }

        videos = found
        adapter = VideoPagerAdapter(videos)
        pager.adapter = adapter
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                playAt(position)
            }
        })
        if (videos.isEmpty()) showMessage("هنوز ویدیویی در حافظه پیدا نکردم.")
        else playAt(0)
    }

    private fun playAt(position: Int) {
        if (videos.isEmpty() || position !in videos.indices) return
        val current = player ?: ExoPlayer.Builder(this).build().also { player = it }
        current.setMediaItem(MediaItem.fromUri(videos[position].uri))
        current.repeatMode = Player.REPEAT_MODE_ONE
        current.prepare()
        current.playWhenReady = true

        pager.post {
            val holder = (pager.getChildAt(0) as? RecyclerView)
                ?.findViewHolderForAdapterPosition(position) as? VideoPagerAdapter.VideoHolder
            holder?.bindPlayer(current)
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
    }

    override fun onResume() {
        super.onResume()
        if (videos.isNotEmpty()) player?.play()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun formatDuration(ms: Long): String {
        val seconds = TimeUnit.MILLISECONDS.toSeconds(ms)
        return String.format("%d:%02d", seconds / 60, seconds % 60)
    }

    inner class VideoPagerAdapter(private val items: List<VideoItem>) :
        RecyclerView.Adapter<VideoPagerAdapter.VideoHolder>() {

        inner class VideoHolder(val root: FrameLayout) : RecyclerView.ViewHolder(root) {
            private val videoView = PlayerView(this@MainActivity).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            private val nameView = TextView(this@MainActivity).apply {
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
                setPadding(18, 12, 18, 12)
                setBackgroundColor(0x66000000)
            }
            private val durationView = TextView(this@MainActivity).apply {
                setTextColor(android.graphics.Color.WHITE)
                textSize = 12f
                setPadding(18, 8, 18, 8)
                setBackgroundColor(0x55000000)
            }

            init {
                root.setBackgroundColor(android.graphics.Color.BLACK)
                root.addView(videoView)
                val info = android.widget.LinearLayout(this@MainActivity).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    addView(nameView)
                    addView(durationView)
                }
                val infoParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.BOTTOM or android.view.Gravity.START
                ).apply { setMargins(12, 12, 12, 36) }
                root.addView(info, infoParams)

                root.setOnClickListener {
                    val p = player ?: return@setOnClickListener
                    if (p.isPlaying) p.pause() else p.play()
                }
            }

            fun bind(item: VideoItem) {
                nameView.text = item.name
                durationView.text = formatDuration(item.durationMs)
                videoView.player = null
            }

            fun bindPlayer(p: ExoPlayer?) {
                videoView.player = p
            }
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VideoHolder {
            return VideoHolder(FrameLayout(this@MainActivity))
        }

        override fun onBindViewHolder(holder: VideoHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        override fun onViewRecycled(holder: VideoHolder) {
            holder.bindPlayer(null)
            super.onViewRecycled(holder)
        }

    }
}
