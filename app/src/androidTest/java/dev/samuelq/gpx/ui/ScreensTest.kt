package dev.samuelq.gpx.ui

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import dev.samuelq.gpx.MainActivity
import dev.samuelq.gpx.R
import dev.samuelq.gpx.container
import dev.samuelq.gpx.data.track.TrackLabel
import dev.samuelq.gpx.targetContext
import dev.samuelq.gpx.waitFor
import java.io.File
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Screenshots of the main screens, light and dark, into Download/screens for review. Not a check:
 * the screens workflow runs it alone on an emulator, with a real map in the test assets.
 */
@RunWith(AndroidJUnit4::class)
class ScreensTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun string(id: Int) = targetContext.getString(id)

    @Test
    fun screens() {
        val map = runCatching { instrumentation.context.assets.open(MAP_ASSET).use { it.readBytes() } }.getOrNull()
        assumeTrue("needs $MAP_ASSET in the test assets", map != null)
        // The app's own locale, as Spanish users get it; the system's stays as it is.
        shell("cmd locale set-app-locales ${targetContext.packageName} --locales es-ES")
        seed(map!!)
        for (dark in listOf(false, true)) {
            shell("cmd uimode night ${if (dark) "yes" else "no"}")
            Thread.sleep(1_000)
            capture(if (dark) "dark" else "light")
        }
        shell("cmd uimode night no")
    }

    private fun capture(theme: String) {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            settle()
            // A cold start draws the basemap's first tiles slowly.
            settle()
            shot("1-mapa-$theme")

            // The emulator's GPS is set inside the loop, which starts hidden.
            val loop = runBlocking { container.trackRepository.tracks.first() }.first { it.trackName == LOOP }
            runBlocking { container.trackRepository.setVisible(loop.id, false) }
            compose.onNodeWithContentDescription(string(R.string.map_follow_location)).performClick()
            settle()
            settle()
            shot("1b-ubicacion-$theme")
            compose.onNodeWithText(string(R.string.zone_filter)).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("en la zona", substring = true), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            settle()
            shot("1c-zona-$theme")
            compose.onNodeWithText("en la zona", substring = true).performClick()
            runBlocking { container.trackRepository.setVisible(loop.id, true) }
            compose.onNodeWithContentDescription(string(R.string.map_stop_location)).performClick()

            compose.onNodeWithContentDescription(string(R.string.library_title)).performClick()
            waitForText(LOOP)
            settle()
            shot("2-rutas-$theme")

            compose.onNodeWithText(LOOP).performClick()
            settle()
            shot("3-ruta-$theme")

            compose.onNodeWithContentDescription(string(R.string.library_title)).performClick()
            waitForText(OTHER)
            compose.onNodeWithText(string(R.string.library_filter_area)).performClick()
            // The map was framed on the loop, which the other is well clear of.
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(OTHER), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
            waitForText(LOOP)
            shot("2b-rutas-zona-$theme")
            compose.onNodeWithText(LOOP).performClick()
            settle()

            compose.onNodeWithContentDescription(string(R.string.track_manage)).performClick()
            compose.onNodeWithText(string(R.string.clean_action)).performClick()
            waitForText(string(R.string.clean_save))
            settle()
            shot("3b-limpiar-$theme")
            compose.onAllNodesWithContentDescription(string(R.string.settings_maps_show))[0].performClick()
            settle()
            shot("3c-limpiar-tramo-$theme")
            compose.onNodeWithText(string(R.string.clean_save)).performClick()
            settle()
            shot("3d-limpia-$theme")

            compose.onNodeWithText(string(R.string.follow_start)).performTouchInput { longClick() }
            // The replay runs at about 10 m/s. Compose draws only as the test clock advances.
            repeat(20) {
                Thread.sleep(1_000)
                compose.waitForIdle()
            }
            shot("4-siguiendo-$theme")
            container.recordingController.discard(TrackLabel("", ""))
            waitFor(message = "recording stopped") {
                container.recordingController.state.first() !is dev.samuelq.gpx.data.record.RecordingState.Active
            }

            scenario.recreate()
            settle()
            compose.onNodeWithContentDescription(string(R.string.settings_title)).performClick()
            settle()
            shot("5-ajustes-$theme")
        } finally {
            scenario.close()
        }
    }

    private fun seed(map: ByteArray) {
        val repository = container.trackRepository
        val ids = runBlocking { repository.tracks.first() }.map { it.id }
        repository.deleteLater(ids)
        repository.commitDelete(ids)
        if (container.mapStore.maps.value.isEmpty()) {
            runBlocking { container.mapStore.import(download("andorra.map", map)) }
        }
        listOf(
            loop(LOOP, 42.512, 1.528, radius = 0.012, start = "2026-10-04T09:00:00Z"),
            loop(OTHER, 42.530, 1.575, radius = 0.009, start = "2026-11-08T10:30:00Z"),
        ).forEach { (name, gpx) ->
            val file = File(targetContext.cacheDir, "$name.gpx").apply { writeText(gpx) }
            runBlocking { repository.import(Uri.fromFile(file)).getOrThrow() }
            file.delete()
        }
    }

    /** A wobbly loop with a climb, about [radius] degrees across. */
    private fun loop(name: String, lat: Double, lon: Double, radius: Double, start: String): Pair<String, String> {
        val begin = Instant.parse(start)
        val gpx = buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<gpx version="1.1" creator="screens" xmlns="http://www.topografix.com/GPX/1/1">""")
            appendLine("<trk><name>$name</name><trkseg>")
            val points = 240
            // Back and forth over two stretches, as with a dog.
            val order = (0..100) + (99 downTo 97) + (98..101) + (100 downTo 97) + (98..180) + (179 downTo 178) + (179..points)
            order.forEachIndexed { step, i ->
                val a = 2 * Math.PI * i / points
                val wobble = 1 + 0.12 * sin(5 * a)
                val pLat = lat + radius * wobble * sin(a)
                val pLon = lon + radius * 1.3 * wobble * cos(a)
                val ele = 1100 + 250 * sin(a / 2) + 15 * sin(9 * a)
                appendLine("""<trkpt lat="$pLat" lon="$pLon"><ele>$ele</ele><time>${begin.plusSeconds(25L * step)}</time></trkpt>""")
            }
            appendLine("</trkseg></trk></gpx>")
        }
        return name to gpx
    }

    private fun download(name: String, bytes: ByteArray): Uri {
        val values = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name) }
        val uri = targetContext.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        targetContext.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        return uri
    }

    private fun waitForText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** Compose idle, then time for map tiles to draw. */
    private fun settle() {
        repeat(6) {
            compose.waitForIdle()
            Thread.sleep(1_000)
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "$name.png")
            put(MediaStore.Downloads.MIME_TYPE, "image/png")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/screens")
        }
        val resolver = targetContext.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
    }

    private companion object {
        const val MAP_ASSET = "screens/andorra.map"
        const val LOOP = "Circular de Engolasters"
        const val OTHER = "Collada de Beixalis"
    }
}
