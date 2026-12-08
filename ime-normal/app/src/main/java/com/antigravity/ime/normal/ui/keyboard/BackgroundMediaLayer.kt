package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.antigravity.ime.normal.core.BackgroundType
import java.io.File

/**
 * Renders the keyboard background with lazy view creation:
 * - DARK / LIGHT solid fill: zero child views, zero GPU TextureView overhead.
 * - IMAGE (PNG/JPG/WebP/animated GIF): lazily attaches ImageView with CENTER_CROP.
 * - VIDEO (MP4/WebM): lazily attaches TextureView + silent looping MediaPlayer.
 */
class BackgroundMediaLayer(context: Context) : FrameLayout(context) {

    private var imageView: ImageView? = null
    private var textureView: TextureView? = null

    private var currentType: BackgroundType = BackgroundType.DARK
    private var currentPath: String? = null
    private var animatedDrawable: AnimatedImageDrawable? = null
    private var mediaPlayer: MediaPlayer? = null
    private var surface: Surface? = null
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var isVisibleToUser: Boolean = false
    private var isPrepared: Boolean = false

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        setBackgroundColor(Color.rgb(18, 18, 22))
    }

    private fun ensureImageView(): ImageView {
        return imageView ?: ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }.also { imageView = it }
    }

    private fun ensureTextureView(): TextureView {
        return textureView ?: TextureView(context).apply {
            visibility = View.GONE
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    surface?.release()
                    surface = Surface(st)
                    if (currentType == BackgroundType.VIDEO) {
                        prepareVideo()
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    updateVideoCenterCrop()
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    releaseVideo()
                    surface?.release()
                    surface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
            addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }.also { textureView = it }
    }

    fun configure(type: BackgroundType, mediaPath: String?) {
        if (currentType == type && currentPath == mediaPath) return
        currentType = type
        currentPath = mediaPath

        releaseImage()
        releaseVideo()

        when (type) {
            BackgroundType.DARK -> {
                setBackgroundColor(Color.rgb(18, 18, 22))
                imageView?.visibility = View.GONE
                textureView?.visibility = View.GONE
            }
            BackgroundType.LIGHT -> {
                setBackgroundColor(Color.rgb(242, 242, 246))
                imageView?.visibility = View.GONE
                textureView?.visibility = View.GONE
            }
            BackgroundType.IMAGE -> {
                setBackgroundColor(Color.BLACK)
                textureView?.visibility = View.GONE
                val file = mediaPath?.let { File(it) }
                if (file != null && file.exists()) {
                    val iv = ensureImageView()
                    iv.visibility = View.VISIBLE
                    loadImageFile(iv, file)
                } else {
                    imageView?.visibility = View.GONE
                }
            }
            BackgroundType.VIDEO -> {
                setBackgroundColor(Color.BLACK)
                imageView?.visibility = View.GONE
                val file = mediaPath?.let { File(it) }
                if (file != null && file.exists()) {
                    val tv = ensureTextureView()
                    tv.visibility = View.VISIBLE
                    if (tv.isAvailable) {
                        prepareVideo()
                    }
                } else {
                    textureView?.visibility = View.GONE
                }
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (currentType == BackgroundType.VIDEO) {
            updateVideoCenterCrop()
        }
    }

    fun onKeyboardShown() {
        isVisibleToUser = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable?.start()
        }
        try {
            if (currentType == BackgroundType.VIDEO) {
                if (mediaPlayer == null && surface != null && currentPath != null) {
                    prepareVideo()
                } else if (isPrepared && mediaPlayer?.isPlaying == false) {
                    updateVideoCenterCrop()
                    mediaPlayer?.start()
                }
            }
        } catch (_: IllegalStateException) {
        }
    }

    fun onKeyboardHidden() {
        isVisibleToUser = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable?.stop()
        }
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        } catch (_: IllegalStateException) {
        }
    }

    fun onTrimMemory() {
        if (!isVisibleToUser) {
            releaseImage()
            releaseVideo()
            currentPath = null
        }
    }

    fun releaseAll() {
        releaseImage()
        releaseVideo()
        surface?.release()
        surface = null
    }

    private fun loadImageFile(iv: ImageView, file: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(file)
                val drawable: Drawable = ImageDecoder.decodeDrawable(source)
                iv.setImageDrawable(drawable)
                if (drawable is AnimatedImageDrawable) {
                    animatedDrawable = drawable
                    if (isVisibleToUser) drawable.start()
                }
            } else {
                iv.setImageURI(android.net.Uri.fromFile(file))
            }
        } catch (_: Exception) {
            iv.visibility = View.GONE
        }
    }

    private fun prepareVideo() {
        val path = currentPath ?: return
        val surf = surface ?: return
        releaseVideo()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                setSurface(surf)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h ->
                    this@BackgroundMediaLayer.videoWidth = w
                    this@BackgroundMediaLayer.videoHeight = h
                    updateVideoCenterCrop()
                }
                setOnCompletionListener { player ->
                    try {
                        player.seekTo(0)
                        if (isVisibleToUser) player.start()
                    } catch (_: Exception) {
                    }
                }
                setOnPreparedListener {
                    isPrepared = true
                    updateVideoCenterCrop()
                    if (isVisibleToUser) {
                        it.start()
                    }
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            releaseVideo()
        }
    }

    private fun updateVideoCenterCrop() {
        val tv = textureView ?: return
        val vw = tv.width.toFloat()
        val vh = tv.height.toFloat()
        if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return

        val scaleX = vw / videoWidth.toFloat()
        val scaleY = vh / videoHeight.toFloat()
        val maxScale = maxOf(scaleX, scaleY)

        val scaledW = videoWidth * maxScale
        val scaledH = videoHeight * maxScale
        val dx = (vw - scaledW) * 0.5f
        val dy = (vh - scaledH) * 0.5f

        val matrix = Matrix()
        matrix.setScale(scaledW / vw, scaledH / vh)
        matrix.postTranslate(dx, dy)
        tv.setTransform(matrix)
    }

    private fun releaseImage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            animatedDrawable?.stop()
        }
        animatedDrawable = null
        imageView?.setImageDrawable(null)
    }

    private fun releaseVideo() {
        isPrepared = false
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        videoWidth = 0
        videoHeight = 0
    }
}
