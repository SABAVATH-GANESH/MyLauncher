package com.example.mylauncher

import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.*
import android.view.MotionEvent
import android.view.View
import android.view.VelocityTracker

import android.view.animation.DecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.example.mylauncher.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

    // Swipe/gesture tracking
    private var downY = 0f
    private var lastY = 0f
    private var isDrawerOpen = false
    private var velocityTracker: VelocityTracker? = null

    private val FLING_THRESHOLD = 1200  // how fast to count as fling
    private val MIN_DRAG_DISTANCE = 100 // min drag distance for open/close decision

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        enterImmersiveMode()
        prepareDrawer()
        loadApps()
        setupGestures()
        startClock()
    }

    private fun enterImmersiveMode() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        window.statusBarColor = Color.TRANSPARENT
    }

    private fun prepareDrawer() {
        binding.appDrawer.post {
            binding.appDrawer.translationY = binding.appDrawer.height.toFloat()
            binding.dimBackground.alpha = 0f
            binding.dimBackground.visibility = View.GONE
            binding.blurOverlay.alpha = 0f
            binding.blurOverlay.visibility = View.GONE
        }
    }

    private fun setupGestures() {
        binding.homeRoot.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    lastY = downY
                    velocityTracker = VelocityTracker.obtain()
                    velocityTracker?.addMovement(event)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val moveY = event.rawY
                    val deltaY = moveY - lastY
                    lastY = moveY

                    val currentTranslation = binding.appDrawer.translationY
                    val newTranslation = (currentTranslation + deltaY)
                        .coerceIn(0f, binding.appDrawer.height.toFloat())

                    binding.appDrawer.translationY = newTranslation
                    updateBackgroundAlpha(newTranslation)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()

                    val drawerHeight = binding.appDrawer.height
                    val currentY = binding.appDrawer.translationY

                    when {
                        // Fast fling up → open fully
                        velocityY < -FLING_THRESHOLD -> showDrawer(true)
                        // Fast fling down → close fully
                        velocityY > FLING_THRESHOLD -> showDrawer(false)
                        // Released near top → open
                        currentY < drawerHeight / 2 -> showDrawer(true)
                        // Released near bottom → close
                        else -> showDrawer(false)
                    }
                    true
                }

                else -> false
            }
        }

        binding.dimBackground.setOnClickListener { showDrawer(false) }
    }

    private fun updateBackgroundAlpha(translationY: Float) {
        val progress = 1f - (translationY / binding.appDrawer.height)
        binding.dimBackground.apply {
            visibility = View.VISIBLE
            alpha = progress * 0.5f
        }
        binding.blurOverlay.alpha = progress
    }

    private fun loadApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val apps = pm.queryIntentActivities(intent, 0)
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        val adapter = AppListAdapter(apps, pm) { info: ResolveInfo ->
            val launchIntent = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
            launchIntent?.let { startActivity(it) }
        }

        binding.appList.layoutManager = GridLayoutManager(this, 4)
        binding.appList.adapter = adapter
    }

    private fun showDrawer(show: Boolean) {
        isDrawerOpen = show
        val targetY = if (show) 0f else binding.appDrawer.height.toFloat()

        binding.dimBackground.apply {
            if (show) visibility = View.VISIBLE
            animate().alpha(if (show) 0.5f else 0f)
                .setDuration(250)
                .withEndAction { if (!show) visibility = View.GONE }
                .start()
        }

        applyBlur(show)

        binding.appDrawer.animate()
            .translationY(targetY)
            .setInterpolator(DecelerateInterpolator())
            .setDuration(250)
            .withStartAction {
                if (show) {
                    window.statusBarColor = Color.WHITE
                    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    binding.timeText.visibility = View.VISIBLE
                    binding.batteryText.visibility = View.VISIBLE
                } else {
                    binding.timeText.visibility = View.GONE
                    binding.batteryText.visibility = View.GONE
                }
            }
            .withEndAction {
                if (!show) enterImmersiveMode()
            }
            .start()
    }

    private fun applyBlur(show: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (show) {
                binding.blurOverlay.apply {
                    visibility = View.VISIBLE
                    setRenderEffect(RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP))
                    animate().alpha(1f).setDuration(250).start()
                }
            } else {
                binding.blurOverlay.animate()
                    .alpha(0f)
                    .setDuration(250)
                    .withEndAction { binding.blurOverlay.visibility = View.GONE }
                    .start()
            }
        }
    }

    private fun startClock() {
        handler.post(object : Runnable {
            override fun run() {
                if (isDrawerOpen) {
                    binding.timeText.text = timeFormat.format(Date())
                    val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
                    binding.batteryText.text =
                        "${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%"
                }
                handler.postDelayed(this, 1000)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        enterImmersiveMode()
    }
}
