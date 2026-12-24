package com.donzyx.ide.core.platform

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Activity-scoped bridge for external system intents (Photo Picker, Camera, Microphone permission,
 * System Voice Input). Registering launchers on MainActivity guarantees callbacks survive
 * ModalBottomSheet dismissal, NavHost transitions, low-RAM recreation, and OEM ROM restarts.
 */
interface ActivityBridge {
    fun pickImageForChat()
    fun pickImageForProfile()
    fun capturePhotoForChat()
    fun requestMicPermission()
    fun launchSystemVoiceInput()
    fun requestStoragePermission()
    fun requestMediaProjection()
    fun pickProjectTreeFolder()
}

object NoOpActivityBridge : ActivityBridge {
    override fun pickImageForChat() {}
    override fun pickImageForProfile() {}
    override fun capturePhotoForChat() {}
    override fun requestMicPermission() {}
    override fun launchSystemVoiceInput() {}
    override fun requestStoragePermission() {}
    override fun requestMediaProjection() {}
    override fun pickProjectTreeFolder() {}
}

val LocalActivityBridge = staticCompositionLocalOf<ActivityBridge> { NoOpActivityBridge }
