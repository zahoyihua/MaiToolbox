package com.sdgb.toolbox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.MaiAccount
import com.sdgb.toolbox.nav.Routes
import com.sdgb.toolbox.nav.switchTab
import com.sdgb.toolbox.theme.GlassSurface
import com.sdgb.toolbox.ui.components.BarVisibility
import com.sdgb.toolbox.ui.components.ConnectedButtons
import com.sdgb.toolbox.ui.components.EmptyHint
import com.sdgb.toolbox.ui.components.GlassBottomBar
import com.sdgb.toolbox.ui.components.MaiButton
import com.sdgb.toolbox.ui.components.MaiButtonStyle
import com.sdgb.toolbox.ui.components.MaiIconButton
import com.sdgb.toolbox.ui.components.MaiScaffold
import com.sdgb.toolbox.ui.components.MainTab
import com.sdgb.toolbox.ui.components.bouncyClickable
import com.sdgb.toolbox.ui.components.rememberBarVisibleFor
import com.sdgb.toolbox.ui.components.rememberMaiSnack
import androidx.navigation.NavController

/** 屏幕 1：首页。头部账号卡 + 账号操作 + 数据轮播 + 三个工具入口。 */
@Composable
fun HomeScreen(store: AppStore, nav: NavController) {
    val accounts by store.accounts.collectAsState(initial = emptyList())
    val currentId by store.currentAccountId.collectAsState(initial = "")
    val scores by store.scores.collectAsState(initial = emptyList())
    val favorites by store.favorites.collectAsState(initial = emptyList())
    val account = accounts.firstOrNull { it.localId == currentId } ?: accounts.firstOrNull()

    val scroll = rememberScrollState()
    val barVisible by rememberBarVisibleFor(scroll)
    val snack = rememberMaiSnack()

    MaiScaffold(
        snack = snack,
        bottomBar = {
            BarVisibility(barVisible) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End
                ) {
                    MaiIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "更新账号",
                        size = 56.dp,
                        style = MaiButtonStyle.Filled,
                        onClick = { nav.navigate(Routes.UPDATE_ACCOUNT) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    GlassBottomBar(
                        selected = MainTab.Home,
                        onSelect = { nav.switchTab(it) }
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            HomeHeader(account = account, onClick = { nav.navigate(Routes.RENDER) })

            Spacer(Modifier.height(16.dp))

            ConnectedButtons(
                items = listOf(
                    "更新账号" to { nav.navigate(Routes.UPDATE_ACCOUNT) },
                    "添加账号" to { nav.navigate(Routes.ADD_ACCOUNT) },
                    "更换账号" to { nav.navigate(Routes.ACCOUNT_SWITCH) }
                ),
                style = MaiButtonStyle.Tonal
            )

            Spacer(Modifier.height(16.dp))

            val cards = listOf(
                HomeCard("Rating", account?.rating?.toString() ?: "—", "当前账号 Rating", Icons.Rounded.Album) {
                    nav.navigate(Routes.RENDER)
                },
                HomeCard("成绩", scores.size.toString(), "已记录的成绩条目", Icons.Rounded.Style) {
                    nav.switchTab(MainTab.Songs)
                },
                HomeCard("收藏", favorites.size.toString(), "已收录的收藏品", Icons.Rounded.Storefront) {
                    nav.navigate(Routes.FAVORITES)
                },
                HomeCard("区域", "区域", "区域收藏品查询", Icons.Rounded.Explore) {
                    nav.navigate(Routes.AREA)
                }
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 16.dp)
            ) {
                itemsIndexed(cards) { index, card ->
                    CarouselCard(
                        card = card,
                        width = if (index == 0) 248.dp else 184.dp
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            MaiButton(
                text = "收藏品查询",
                icon = Icons.Rounded.Add,
                style = MaiButtonStyle.Glass,
                onClick = { nav.navigate(Routes.FAVORITES) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            MaiButton(
                text = "区域查询",
                icon = Icons.Rounded.Add,
                style = MaiButtonStyle.Glass,
                onClick = { nav.navigate(Routes.AREA) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            MaiButton(
                text = "妙妙小工具",
                icon = Icons.Rounded.Add,
                style = MaiButtonStyle.Glass,
                onClick = { nav.navigate(Routes.TOOLS) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(220.dp))
        }
    }
}

private data class HomeCard(
    val title: String,
    val value: String,
    val caption: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
private fun CarouselCard(card: HomeCard, width: androidx.compose.ui.unit.Dp) {
    val cs = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .width(width)
            .height(280.dp),
        corner = 16.dp,
        fillAlpha = 0.52f
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .bouncyClickable(onClick = card.onClick)
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = card.icon,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = card.value,
                fontSize = 40.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )
            Text(
                text = card.caption,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onSurface
            )
        }
    }
}

/** 头部账号卡：228dp 高，内部叠放头像、账号名与 Rating / 游玩 / UID。 */
@Composable
private fun HomeHeader(account: MaiAccount?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp),
        corner = 20.dp,
        fillAlpha = 0.46f
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .bouncyClickable(onClick = onClick)
                .padding(16.dp)
        ) {
            if (account == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(cs.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "还没有绑定账号",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "点击这里添加第一个舞萌账号",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(cs.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = account.name,
                            fontSize = 25.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "maimai",
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth()) {
                        HeaderCell("Rating", weight = 1.1f)
                        HeaderCell("游玩", weight = 1f)
                        HeaderCell("UID", weight = 1.3f)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        HeaderValue(account.rating.toString(), weight = 1.1f)
                        HeaderValue(account.playCount.toString(), weight = 1f)
                        HeaderValue(account.userId, weight = 1.3f)
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.HeaderCell(text: String, weight: Float) {
    Box(Modifier.weight(weight), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.HeaderValue(text: String, weight: Float) {
    Box(Modifier.weight(weight), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
