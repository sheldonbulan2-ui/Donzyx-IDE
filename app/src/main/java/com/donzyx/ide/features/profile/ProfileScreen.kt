package com.donzyx.ide.features.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.donzyx.ide.core.platform.LocalActivityBridge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ChatThreadEntity
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onSignedOut: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    val archivedChats by container.database.chatDao().observeArchivedThreads().collectAsState(initial = emptyList())

    val email = remember { container.keystore.getString(KeystoreManager.KEY_AUTH_EMAIL).orEmpty().ifBlank { "No email" } }
    var displayNameInput by remember(settings.displayName) { mutableStateOf(settings.displayName) }
    var savingName by remember { mutableStateOf(false) }

    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordOtpCode by remember { mutableStateOf("") }
    var sendingPasswordOtp by remember { mutableStateOf(false) }
    var otpCooldownSec by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var changingPassword by remember { mutableStateOf(false) }
    var passwordMsg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(otpCooldownSec) {
        if (otpCooldownSec > 0) {
            kotlinx.coroutines.delay(1000L)
            otpCooldownSec -= 1
        }
    }

    var avatarBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var deleteCandidate by remember { mutableStateOf<ChatThreadEntity?>(null) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(settings.avatarPath) {
        avatarBitmap = withContext(Dispatchers.IO) {
            val f = settings.avatarPath.takeIf { it.isNotBlank() }?.let(::File)
            if (f != null && f.exists() && f.isFile) {
                runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
            } else null
        }
    }

    fun saveAvatarFromUri(uri: Uri) {
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                    val targetSize = 512
                    var sample = 1
                    while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val decoded = context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    } ?: return@runCatching null

                    val side = minOf(decoded.width, decoded.height)
                    val x = (decoded.width - side) / 2
                    val y = (decoded.height - side) / 2
                    val cropped = Bitmap.createBitmap(decoded, x, y, side, side)
                    if (cropped !== decoded) decoded.recycle()
                    val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
                    if (scaled !== cropped) cropped.recycle()

                    val outDir = File(context.filesDir, "profile").apply { mkdirs() }
                    val outFile = File(outDir, "avatar_${System.currentTimeMillis()}.jpg")
                    // Clean old avatar files so storage never grows
                    outDir.listFiles()?.forEach { if (it != outFile) it.delete() }
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
                    }
                    scaled.recycle()
                    outFile.absolutePath
                }.getOrNull()
            }
            if (savedPath != null) {
                container.settingsStore.setAvatarPath(savedPath)
                onToast("Profile photo updated", false)
            } else {
                onToast("Could not load selected image. Try another photo.", true)
            }
        }
    }

    val bridge = LocalActivityBridge.current
    val pickedAvatar by container.pickedProfileAvatarUri.collectAsState()

    LaunchedEffect(pickedAvatar) {
        val uri = pickedAvatar ?: return@LaunchedEffect
        container.pickedProfileAvatarUri.value = null
        saveAvatarFromUri(uri)
    }

    fun openPhotoPicker() {
        Handler(Looper.getMainLooper()).post { bridge.pickImageForProfile() }
    }

    val initials = remember(settings.displayName, email) {
        val source = settings.displayName.ifBlank { email.substringBefore('@') }.trim()
        source.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "D" }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Profile", subtitle = email, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            // Avatar + Identity Card
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clickable(onClick = ::openPhotoPicker)
                    ) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap!!.asImageBitmap(),
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(2.dp, c.accent, CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(c.accent, Color(0xFF7C3AED)))),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    initials,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = c.surfaceElevated,
                            border = BorderStroke(1.dp, c.border),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = "Change Photo", tint = c.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(settings.displayName, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text(email, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonzyxButton(
                            text = if (avatarBitmap != null) "Change Photo" else "Add Photo",
                            variant = ButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.CameraAlt,
                            onClick = ::openPhotoPicker
                        )
                        if (avatarBitmap != null) {
                            DonzyxButton(
                                text = "Remove",
                                variant = ButtonVariant.Destructive,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            settings.avatarPath.takeIf { it.isNotBlank() }?.let { File(it).delete() }
                                        }
                                        container.settingsStore.setAvatarPath("")
                                        onToast("Profile photo removed", false)
                                    }
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                DonzyxTextField(
                    value = displayNameInput,
                    onValueChange = { displayNameInput = it },
                    label = "Display Name",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                DonzyxButton(
                    text = "Save Name",
                    loading = savingName,
                    onClick = {
                        val clean = displayNameInput.trim()
                        if (clean.isEmpty()) {
                            onToast("Enter a display name", true)
                            return@DonzyxButton
                        }
                        savingName = true
                        scope.launch {
                            container.settingsStore.setDisplayName(clean)
                            container.keystore.putString(KeystoreManager.KEY_AUTH_NAME, clean)
                            val remoteRes = container.authService.updateProfileName(clean)
                            savingName = false
                            if (remoteRes.isSuccess) {
                                onToast("Profile updated", false)
                            } else {
                                onToast("Saved locally (cloud sync skipped: ${remoteRes.exceptionOrNull()?.message})", false)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Change Password Card (live TiDB Cloud API + mandatory 6-digit Email OTP)
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.accent, modifier = Modifier.size(20.dp))
                    Text("Change Password (OTP Protected)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Requires a 6-digit verification code sent to $email. Leave current password blank only if you signed in with Google/OTP without setting a password yet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted
                )
                Spacer(Modifier.height(8.dp))
                DonzyxTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it },
                    label = "Current Password",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                DonzyxTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = "New Password (min 8 chars)",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                DonzyxTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = "Confirm New Password",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DonzyxTextField(
                        value = passwordOtpCode,
                        onValueChange = { passwordOtpCode = it.filter(Char::isDigit).take(6) },
                        label = "6-Digit Email OTP",
                        placeholder = "123456",
                        modifier = Modifier.weight(1f)
                    )
                    DonzyxButton(
                        text = if (otpCooldownSec > 0) "Resend (${otpCooldownSec}s)" else "Send OTP",
                        variant = ButtonVariant.Secondary,
                        loading = sendingPasswordOtp,
                        enabled = !sendingPasswordOtp && otpCooldownSec == 0,
                        onClick = {
                            passwordMsg = null
                            sendingPasswordOtp = true
                            scope.launch {
                                val res = container.authService.sendChangePasswordOtp()
                                sendingPasswordOtp = false
                                res.onSuccess { msg ->
                                    otpCooldownSec = 60
                                    passwordMsg = msg to false
                                    onToast(msg, false)
                                }.onFailure { err ->
                                    passwordMsg = (err.message ?: "Failed sending OTP") to true
                                }
                            }
                        }
                    )
                }
                passwordMsg?.let { (msg, isErr) ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = if (isErr) c.error else c.success)
                }
                Spacer(Modifier.height(10.dp))
                DonzyxButton(
                    text = "Verify OTP & Update Password",
                    loading = changingPassword,
                    onClick = {
                        passwordMsg = null
                        when {
                            newPassword.length < 8 -> passwordMsg = "New password must be at least 8 characters." to true
                            newPassword != confirmPassword -> passwordMsg = "Passwords do not match." to true
                            passwordOtpCode.length != 6 -> passwordMsg = "Tap 'Send OTP' and enter the 6-digit code sent to $email." to true
                            else -> {
                                changingPassword = true
                                scope.launch {
                                    val res = container.authService.changePassword(currentPassword, newPassword, passwordOtpCode)
                                    changingPassword = false
                                    res.onSuccess { msg ->
                                        currentPassword = ""
                                        newPassword = ""
                                        confirmPassword = ""
                                        passwordOtpCode = ""
                                        otpCooldownSec = 0
                                        passwordMsg = msg to false
                                        onToast(msg, false)
                                    }.onFailure { err ->
                                        passwordMsg = (err.message ?: "Failed to update password") to true
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Archived Chats Card
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, tint = c.info, modifier = Modifier.size(20.dp))
                    Text("Archived Chats", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                    DonzyxBadge("${archivedChats.size}", color = c.info)
                }
                Spacer(Modifier.height(8.dp))
                if (archivedChats.isEmpty()) {
                    Text(
                        "No archived chats yet. Tap the Archive icon in AI Chat to move conversations here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted
                    )
                } else {
                    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
                    archivedChats.forEachIndexed { idx, thread ->
                        if (idx > 0) HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(thread.title.ifBlank { "Untitled Chat" }, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, maxLines = 1)
                                Text(fmt.format(Date(thread.updatedAtMs)), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                            }
                            IconButton(onClick = {
                                container.chatTurnController.openThread(thread.id)
                                onOpenChat(thread.id)
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open", tint = c.accent, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    container.database.chatDao().setArchived(thread.id, false)
                                    onToast("Restored \"${thread.title}\"", false)
                                }
                            }) {
                                Icon(Icons.Rounded.Unarchive, contentDescription = "Unarchive", tint = c.success, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { deleteCandidate = thread }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Sign Out Card
            DonzyxButton(
                text = "Sign Out",
                variant = ButtonVariant.Destructive,
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                onClick = { showSignOutDialog = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(DonzyxSpacing.md))
        }
    }

    deleteCandidate?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Archived Chat?") },
            text = { Text("Permanently remove \"${victim.title}\" and all its messages?") },
            confirmButton = {
                TextButton(onClick = {
                    deleteCandidate = null
                    scope.launch {
                        container.database.chatDao().deleteMessagesForThread(victim.id)
                        container.database.chatDao().deleteThread(victim.id)
                        onToast("Deleted archived chat", false)
                    }
                }) { Text("Delete", color = c.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign Out?") },
            text = { Text("You will need to sign in again to access cloud AI and account settings. Local projects and archived chats stay on your device.") },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutDialog = false
                    container.chatTurnController.stopActiveTurn()
                    container.keystore.clearSession()
                    onSignedOut()
                }) { Text("Sign Out", color = c.error) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") }
            }
        )
    }
}
