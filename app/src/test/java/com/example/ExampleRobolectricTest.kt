package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.camera.model.CameraMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp") // Keep SDK pinned to 36; standard Pixel phone viewport
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches Camera`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Camera", context.getString(R.string.app_name))
    }

    @Test
    fun `camera screen renders photo ev hud pro tools cinematic edit hud and customizers`() {
        composeRule.waitForIdle()
        // In initial PHOTO mode: top-left shows EV 0,0 indicator pill
        composeRule.onNodeWithTag("top_ev_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("top_quick_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("shutter_button").assertIsDisplayed()
        composeRule.onNodeWithTag("camera_mode_carousel").assertIsDisplayed()

        // Scroll HorizontalPager to PRO mode and verify 2-tier controls (ISP + JPG/RAW + quick video shortcut)
        composeRule.onNodeWithTag("mode_tab_${CameraMode.PRO.name}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pro_manual_controls_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("pro_isp_toggle").performClick()
        composeRule.onNodeWithTag("pro_raw_toggle").performClick()
        composeRule.onNodeWithTag("pro_quick_video_button").assertIsDisplayed()

        // Scroll to CINEMATIC mode and open Cinematic depth panel
        composeRule.onNodeWithTag("mode_tab_${CameraMode.CINEMATIC.name}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cinematic_chip_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cinematic_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        // Return to PHOTO mode, open Quick Menu -> Edit HUD -> ADD PHOTO CONTROLS tray -> Done
        composeRule.onNodeWithTag("mode_tab_${CameraMode.PHOTO.name}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_quick_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_menu_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("top_edit_hud_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_photo_controls_tray").assertIsDisplayed()
        composeRule.onNodeWithTag("top_edit_hud_button").performClick()
        composeRule.waitForIdle()

        // Quick Menu -> Style 2D matrix, Liquid Glass customizer & Watermark Studio
        composeRule.onNodeWithTag("top_quick_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_orb_style").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("style_2d_matrix").assertIsDisplayed()
        composeRule.onNodeWithTag("style_palette_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_orb_glass").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("glass_live_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_opt_OFF").performClick()
        composeRule.onNodeWithTag("glass_opt_SUBTLE").performClick()
        composeRule.onNodeWithTag("glass_opt_FULL").performClick()
        composeRule.onNodeWithTag("glass_tint_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("hsv_color_wheel").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_preset_IOS_26").performClick()
        composeRule.onNodeWithTag("gallery_theme_LIGHT").performClick()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_orb_watermark").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watermark_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("watermark_tpl_FILM_35MM").performClick()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_orb_tools").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tools_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("bezier_preset_Ease In").performClick()
        composeRule.onNodeWithTag("bezier_test_button").performClick()
        composeRule.onNodeWithTag("tools_front_mirror").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `video format stabilization flash live and gallery panels open and switch cleanly`() {
        composeRule.waitForIdle()

        // Switch to VIDEO mode so Top-Left displays 1080P 60 FPS Format pill and Stabilization shortcut
        composeRule.onNodeWithTag("mode_tab_${CameraMode.VIDEO.name}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Open Format Panel
        composeRule.onNodeWithTag("top_format_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("format_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("log_on_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("panel_back_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Open Stabilization Panel
        composeRule.onNodeWithTag("top_stabilization_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stabilization_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("stab_mode_HORIZON_LOCK").performClick()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        // Open Flash & Timer Panel
        composeRule.onNodeWithTag("top_flash_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("flash_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("timer_opt_SEC_3").performClick()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()

        // Switch back to PHOTO mode, open Live Photo via Quick Menu, then open Gallery
        composeRule.onNodeWithTag("mode_tab_${CameraMode.PHOTO.name}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_quick_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_orb_live").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("live_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("panel_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_quick_menu_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gallery_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_tab_COLLECTIONS").performClick()
        composeRule.waitForIdle()
    }
}
