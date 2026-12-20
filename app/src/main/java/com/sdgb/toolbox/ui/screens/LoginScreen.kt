package com.sdgb.toolbox.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import com.sdgb.toolbox.data.normalizeServerUrl
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MaiSnack
import com.sdgb.toolbox.ui.components.MaiTextField
import com.sdgb.toolbox.ui.components.MaiTopBar
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 屏幕 21：账号登录 / 注册。
 * 手机号或邮箱 + 密码；注册需要验证码（短信或邮件）。
 */
@Composable
fun LoginScreen(store: AppStore, nav: NavController) {
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val snack = rememberMaiSnack()
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var devCode by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    fun targetIsPhone(value: String) = value.matches(Regex("^1[3-9]\\d{9}$"))

    // 服务器地址在程序里写死，界面不再让用户填写。
    val address = config.baseUrl

    MaiScaffold(snack = snack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            MaiTopBar(onBack = { nav.popBackStack() })
            Spacer(Modifier.height(12.dp))

            Text(
                text = if (isRegister) "注册" else "登陆",
                fontSize = 45.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isRegister) {
                    "手机号或邮箱任选一个，验证码会发到对应的渠道"
                } else {
                    "登录后即可同步你自己的舞萌账号、成绩与收藏品"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(24.dp))
            MaiTextField(
                value = account,
                onValueChange = { account = it.trim() },
                label = "手机号或邮箱",
                leadingIcon = Icons.Rounded.Person,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            Spacer(Modifier.height(12.dp))
            MaiTextField(
                value = password,
                onValueChange = { password = it },
                label = "密码",
                leadingIcon = Icons.Rounded.Lock,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )

            if (isRegister) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MaiTextField(
                        value = code,
                        onValueChange = { input -> code = input.filter { it.isDigit() }.take(6) },
                        label = "验证码",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    MaiButton(
                        text = if (countdown > 0) "${countdown}s" else "获取验证码",
                        style = MaiButtonStyle.Tonal,
                        height = 56.dp,
                        enabled = countdown == 0 && !busy,
                        onClick = {
                            if (address.isBlank()) {
                                error = "先填服务器地址"
                            } else if (account.isBlank()) {
                                error = "先填手机号或邮箱"
                            } else {
                                error = ""
                                busy = true
                                scope.launch {
                                    val channel = if (targetIsPhone(account)) "sms" else "email"
                                    val result = PcBridgeHolder.client
                                        .requestCode(address, account, channel, "register")
                                    busy = false
                                    result.onSuccess { json ->
                                        countdown = 60
                                        devCode = json.optString("code")
                                        val hint = if (devCode.isNotBlank()) {
                                            "开发模式验证码：$devCode"
                                        } else {
                                            "验证码已发送"
                                        }
                                        snack.host.showSnackbar(hint)
                                    }.onFailure {
                                        error = it.message ?: "发送失败"
                                    }
                                }
                            }
                        }
                    )
                }
                if (devCode.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "开发模式验证码：$devCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(12.dp))
                MaiTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = "昵称（可空）",
                    leadingIcon = Icons.Rounded.Person
                )
            }

            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(24.dp))
            MaiButton(
                text = if (isRegister) "注册并登录" else "登陆",
                icon = Icons.Rounded.Lock,
                style = MaiButtonStyle.Filled,
                enabled = !busy,
                onClick = {
                    if (address.isBlank() || account.isBlank() || password.length < 6) {
                        error = "服务器地址、账号、密码（至少 6 位）都要填"
                        return@MaiButton
                    }
                    error = ""
                    busy = true
                    scope.launch {
                        val client = PcBridgeHolder.client
                        val result = if (isRegister) {
                            val phone = if (targetIsPhone(account)) account else ""
                            val email = if (targetIsPhone(account)) "" else account
                            client.register(address, phone, email, password, code, nickname)
                        } else {
                            client.login(address, account, password)
                        }
                        busy = false
                        result.onSuccess { json ->
                            val token = json.optString("token")
                            val name = json.optJSONObject("user")?.optString("nickname").orEmpty()
                            store.setDesktopToken(token)
                            store.setDesktopUser(name.ifBlank { account })
                            store.savePcConfig(
                                config.copy(
                                    baseUrl = normalizeServerUrl(address),
                                    token = token
                                )
                            )
                            snack.host.showSnackbar(if (isRegister) "注册成功，已登录" else "登录成功")
                            nav.popBackStack()
                        }.onFailure {
                            error = it.message ?: "操作失败"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaiButton(
                    text = if (isRegister) "已有账号？去登录" else "没有账号？去注册",
                    style = MaiButtonStyle.Outline,
                    height = 44.dp,
                    onClick = {
                        isRegister = !isRegister
                        error = ""
                        devCode = ""
                    }
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Suppress("unused")
private fun unusedSnack(snack: MaiSnack) = snack
