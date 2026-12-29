package com.cloudpulse.music.ui.screens

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudpulse.music.data.MusicRepository
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 网易云扫码登录（支持一键保存二维码到系统相册本机扫码）+ Cookie 手动导入兜底。
 */
@Composable
fun LoginSheetContent(
    repository: MusicRepository,
    onLoginSuccess: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) } // 0 = 扫码, 1 = Cookie
    var qrKey by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成网易云登录二维码…") }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var cookieInput by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(tab, reloadNonce) {
        if (tab != 0) return@LaunchedEffect
        statusText = "正在生成网易云登录二维码…"
        qrBitmap = null
        val key = repository.createQrKey()
        if (key.isNullOrBlank()) {
            statusText = "二维码生成失败，请点击刷新重试"
            return@LaunchedEffect
        }
        qrKey = key
        val url = repository.buildQrLoginUrl(key)
        qrBitmap = withContext(Dispatchers.Default) { generateQrBitmap(url, 520) }
        statusText = "等待网易云 App 扫码登录…"

        while (isActive && tab == 0) {
            delay(2500L)
            val res = repository.checkQrStatus(key)
            when (res.code) {
                800 -> {
                    statusText = "二维码已过期，请点击刷新"
                    break
                }
                801 -> statusText = "等待扫码（可保存二维码到相册本机扫一扫）"
                802 -> statusText = "已扫码（${res.nickname.orEmpty()}），请在手机上确认登录"
                803 -> {
                    statusText = "登录成功，正在同步歌单…"
                    repository.refreshAccountState()
                    onToast("网易云账号登录成功")
                    onLoginSuccess()
                    break
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("登录网易云音乐", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("扫码登录", "Cookie 导入").forEachIndexed { idx, label ->
                    val active = tab == idx
                    Text(
                        text = label,
                        color = if (active) Color.Black else Color.White.copy(0.75f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.Transparent)
                            .clickable { tab = idx }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        if (tab == 0) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = qrBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "网易云扫码登录二维码",
                            modifier = Modifier.size(182.dp)
                        )
                    } else {
                        CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp)
                    }
                }

                Text(
                    text = statusText,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable { reloadNonce++ }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("刷新二维码", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .clickable(enabled = qrBitmap != null) {
                                scope.launch {
                                    val ok = saveBitmapToGallery(context, qrBitmap!!)
                                    onToast(if (ok) "二维码已保存到系统相册，请打开网易云扫一扫" else "保存失败，请直接截屏扫码")
                                }
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("保存到相册", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "在浏览器登录 music.163.com 后复制 MUSIC_U 值或完整 Cookie 粘贴至下方：",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.5.sp
                )
                OutlinedTextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    placeholder = { Text("MUSIC_U=...", color = Color.White.copy(0.4f)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .clickable(enabled = !importing && cookieInput.isNotBlank()) {
                            scope.launch {
                                importing = true
                                val user = repository.importCookieAndLogin(cookieInput)
                                importing = false
                                if (user != null) {
                                    onToast("欢迎回来，${user.nickname}")
                                    onLoginSuccess()
                                } else {
                                    onToast("Cookie 无效或已过期，请检查后重试")
                                }
                            }
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (importing) "正在验证…" else "验证并导入 Cookie",
                        color = Color.Black,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bmp
}

private suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "cloudpulse_login_qr_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CloudPulse")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
