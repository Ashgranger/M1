package com.example.ui.screens

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.game.config.AvatarPresets
import com.example.game.config.AvatarProfile
import com.example.game.config.RankTier
import com.example.game.progression.ProgressionCatalog
import com.example.game.progression.ProgressionManager
import com.example.game.render.LobbyStudioRenderer
import com.example.game.render.LobbyWeaponPose
import com.example.game.save.PlayerSaveData
import com.example.ui.theme.BioEmerald
import com.example.ui.theme.LegendaryAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SlateArmor
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidObsidian
import com.example.ui.viewmodel.AppScreen

@Composable
fun LobbyScreen(
    save: PlayerSaveData,
    onNavigate: (AppScreen) -> Unit,
    onDeploy: () -> Unit,
    onOpenSpin: () -> Unit,
    onEquipCosmetic: (String) -> Unit,
    onUpdateAvatar: ((AvatarProfile) -> AvatarProfile) -> Unit
) {
    val (rankTier, rankDiv) = RankTier.fromRp(save.rp)
    val xpNeeded = ProgressionManager.xpRequiredForLevel(save.level)
    val spinReady = ProgressionManager.canFreeSpin(save)
    val unclaimedLogin = save.loginStreakDay !in save.claimedLoginDays
    val unclaimedQuests = save.dailyChallenges.any { it.current >= it.target && !it.claimed } ||
        save.weeklyChallenges.any { it.current >= it.target && !it.claimed } ||
        save.unlockedAchievements.any { it !in save.claimedAchievements }

    val pulse = rememberInfiniteTransition(label = "lobbyPulse")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow"
    )

    val context = LocalContext.current
    val studioRenderer = remember { LobbyStudioRenderer(context.applicationContext) }
    var previewGearLevel by remember { mutableIntStateOf(0) } // Default STYLE: show sculpted face, 3D hair & outfit!
    var weaponPose by remember { mutableStateOf(LobbyWeaponPose.VX47) }
    var manualZoomMode by remember { mutableIntStateOf(0) } // 0 = Full, 2 = Face Close-Up
    var showAvatarStudio by remember { mutableStateOf(false) }
    var studioTab by remember { mutableStateOf(AvatarStudioTab.HEROES) }

    BackHandler(enabled = showAvatarStudio) {
        showAvatarStudio = false
    }

    val activePreset = AvatarPresets.byId(save.avatar.presetId)
    val equippedSkin = ProgressionCatalog.COSMETIC_BY_ID[save.equippedCharacterSkin]
    val usePresetColors = save.equippedCharacterSkin == "skin_cyber_scout"
    val effectiveShirtRgb = if (usePresetColors) activePreset.defaultJacketRgb else (equippedSkin?.primaryRgb ?: activePreset.defaultJacketRgb)
    val effectiveAccentRgb = if (usePresetColors) activePreset.defaultAccentRgb else (equippedSkin?.accentRgb ?: activePreset.defaultAccentRgb)
    val equippedChute = ProgressionCatalog.COSMETIC_BY_ID[save.equippedParachute]

    val effectiveFocusMode = if (showAvatarStudio) studioTab.focusMode else manualZoomMode
    val effectiveFramingShiftX = if (showAvatarStudio) {
        if (studioTab.focusMode == 2) 0.16f else 0.42f
    } else 0f

    Box(modifier = Modifier.fillMaxSize().background(VoidObsidian)) {
        // FULL-SCREEN LIVE 360° PUBG / FREE FIRE HERO AVATAR MIRROR STUDIO
        LobbyCharacterMirrorStudio(
            studioRenderer = studioRenderer,
            avatar = save.avatar,
            shirtRgb = effectiveShirtRgb,
            tieAccentRgb = effectiveAccentRgb,
            parachuteRgb = equippedChute?.primaryRgb ?: floatArrayOf(0.22f, 0.30f, 0.42f),
            gearLevel = previewGearLevel,
            weaponPose = weaponPose,
            cameraFocusMode = effectiveFocusMode,
            cameraFramingShiftX = effectiveFramingShiftX,
            modifier = Modifier.fillMaxSize()
        )

        // FLOATING EDGE-ANCHORED LOBBY HUD OVERLAY
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // --- TOP BAR: Brand Title + Level/Rank + Currencies + Spin/Streak ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(
                            text = "ZONE ZERO",
                            style = MaterialTheme.typography.displayMedium,
                            color = NeonCyan
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "LVL ${save.level}",
                                style = MaterialTheme.typography.labelLarge,
                                color = LegendaryAmber
                            )
                            LinearProgressIndicator(
                                progress = { (save.xp.toFloat() / xpNeeded.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.width(82.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = NeonCyan,
                                trackColor = SlateBorder
                            )
                            Surface(
                                color = rankTier.color.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, rankTier.color)
                            ) {
                                Text(
                                    text = "${rankTier.title.uppercase()} ${RankTier.divisionRoman(rankDiv)} · ${save.rp} RP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = rankTier.color,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = if (spinReady) PlasmaMagenta.copy(alpha = 0.28f) else SlateArmor.copy(alpha = 0.80f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (spinReady) PlasmaMagenta else SlateBorder),
                        modifier = Modifier
                            .testTag("lucky_spin_button")
                            .clickable(onClick = onOpenSpin)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.Casino, contentDescription = "Lucky Spin", tint = if (spinReady) PlasmaMagenta else TextSecondary, modifier = Modifier.size(18.dp))
                            Text(if (spinReady) "FREE SPIN" else "SPIN", style = MaterialTheme.typography.labelMedium, color = if (spinReady) TextPrimary else TextSecondary)
                        }
                    }

                    Surface(
                        color = if (unclaimedLogin) BioEmerald.copy(alpha = 0.24f) else SlateArmor.copy(alpha = 0.80f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (unclaimedLogin) BioEmerald else SlateBorder),
                        modifier = Modifier
                            .testTag("login_streak_button")
                            .clickable { onNavigate(AppScreen.CHALLENGES) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.LocalFireDepartment, contentDescription = "Login Streak", tint = LegendaryAmber, modifier = Modifier.size(18.dp))
                            Text("DAY ${save.loginStreakDay}/7", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        }
                    }

                    CurrencyPill(label = "${save.coins}", accent = LegendaryAmber, tag = "COINS")
                    CurrencyPill(label = "${save.gems}", accent = NeonCyan, tag = "GEMS")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // --- MAIN BODY: Left Nav Rail + Open Interactive 3D Hero Stage + Right Deploy / Avatar Studio Panel ---
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                // Left Vertical Tactical Nav Rail (hidden when Avatar Studio is open so 3D hero has wide view!)
                if (!showAvatarStudio) {
                    Column(
                        modifier = Modifier.width(146.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Featured AVATAR STUDIO button right at top of nav rail!
                        LobbyNavItem(
                            label = "AVATAR STUDIO",
                            icon = Icons.Default.Face,
                            tint = NeonCyan,
                            hasBadge = false,
                            highlighted = true,
                            tag = "nav_avatar_studio"
                        ) {
                            showAvatarStudio = true
                        }
                        LobbyNavItem("SHOP", Icons.Default.ShoppingBag, LegendaryAmber, false, false, "nav_shop") { onNavigate(AppScreen.SHOP) }
                        LobbyNavItem("BATTLE PASS", Icons.Default.Star, LegendaryAmber, false, false, "nav_battle_pass") { onNavigate(AppScreen.BATTLE_PASS) }
                        LobbyNavItem("CHALLENGES", Icons.Default.EmojiEvents, PlasmaMagenta, unclaimedQuests || unclaimedLogin, false, "nav_challenges") { onNavigate(AppScreen.CHALLENGES) }
                        LobbyNavItem("STATS & MASTERY", Icons.Default.BarChart, BioEmerald, false, false, "nav_stats") { onNavigate(AppScreen.STATS) }
                        LobbyNavItem("SETTINGS & HUD", Icons.Default.Settings, TextSecondary, false, false, "nav_settings") { onNavigate(AppScreen.SETTINGS) }
                    }
                }

                // Center Transparent 360° Interactive Stage
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Top subtle 360° drag hint + zoom pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = VoidObsidian.copy(alpha = 0.62f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SlateBorder.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "360 Orbit", tint = LegendaryAmber, modifier = Modifier.size(13.dp))
                                Text(
                                    text = if (showAvatarStudio) "DRAG TO INSPECT HERO 360°" else "${activePreset.name} · DRAG TO ORBIT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        if (!showAvatarStudio) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = if (manualZoomMode == 2) NeonCyan.copy(alpha = 0.28f) else VoidObsidian.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (manualZoomMode == 2) NeonCyan else SlateBorder.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .testTag("studio_zoom_toggle")
                                    .clickable {
                                        manualZoomMode = if (manualZoomMode == 0) 2 else 0
                                        if (manualZoomMode == 2) studioRenderer.snapFrontForFaceEdit()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        if (manualZoomMode == 2) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                                        contentDescription = "Zoom Camera",
                                        tint = if (manualZoomMode == 2) NeonCyan else TextPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        if (manualZoomMode == 2) "FULL" else "FACE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (manualZoomMode == 2) NeonCyan else TextPrimary,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }

                    // Transparent 360° orbit drag surface directly over the 3D Hero
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("studio_drag_area")
                            .pointerInput(studioRenderer) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    studioRenderer.addOrbitDelta(dragAmount.x * 0.48f, dragAmount.y * 0.14f)
                                }
                            }
                    )

                    // Bottom Quick Hero Switcher, Gear Tier & Stance Controls (hidden when full Studio panel is open)
                    if (!showAvatarStudio) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Gear Tier Preview (STYLE / LV.1 / LV.2 / LV.3)
                                Row(
                                    modifier = Modifier
                                        .background(VoidObsidian.copy(alpha = 0.72f), RoundedCornerShape(9.dp))
                                        .border(1.dp, SlateBorder, RoundedCornerShape(9.dp))
                                        .padding(horizontal = 4.dp, vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    val labels = listOf("STYLE", "LV.1", "LV.2", "LV.3")
                                    labels.forEachIndexed { lvl, label ->
                                        val active = previewGearLevel == lvl
                                        Surface(
                                            color = if (active) LegendaryAmber.copy(alpha = 0.28f) else Color.Transparent,
                                            shape = RoundedCornerShape(6.dp),
                                            border = if (active) BorderStroke(1.dp, LegendaryAmber) else null,
                                            modifier = Modifier
                                                .testTag("gear_preview_lv$lvl")
                                                .clickable { previewGearLevel = lvl }
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (active) LegendaryAmber else TextSecondary,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                // Expressive PUBG / Free Fire Hero Stance Switcher!
                                Row(
                                    modifier = Modifier
                                        .background(VoidObsidian.copy(alpha = 0.72f), RoundedCornerShape(9.dp))
                                        .border(1.dp, SlateBorder, RoundedCornerShape(9.dp))
                                        .padding(horizontal = 4.dp, vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    LobbyWeaponPose.entries.forEach { pose ->
                                        val active = weaponPose == pose
                                        Surface(
                                            color = if (active) NeonCyan.copy(alpha = 0.26f) else Color.Transparent,
                                            shape = RoundedCornerShape(6.dp),
                                            border = if (active) BorderStroke(1.dp, NeonCyan) else null,
                                            modifier = Modifier
                                                .testTag("weapon_pose_${pose.name.lowercase()}")
                                                .clickable { weaponPose = pose }
                                        ) {
                                            Text(
                                                text = pose.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (active) NeonCyan else TextSecondary,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Instant 1-Tap Hero Preset Strip (Victor, Ghost, Kira, Hayato, Valkyrie, Chrono)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp)
                            ) {
                                items(AvatarPresets.HEROES) { hero ->
                                    val selected = save.avatar.presetId == hero.id
                                    val badge = Color(hero.badgeColor)
                                    Surface(
                                        color = if (selected) badge.copy(alpha = 0.26f) else VoidObsidian.copy(alpha = 0.74f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, if (selected) badge else SlateBorder),
                                        modifier = Modifier
                                            .testTag("quick_hero_${hero.id}")
                                            .clickable {
                                                previewGearLevel = 0
                                                onUpdateAvatar { hero.profile }
                                                onEquipCosmetic("skin_cyber_scout")
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(modifier = Modifier.size(6.dp).background(badge, CircleShape))
                                            Text(
                                                text = hero.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) badge else TextSecondary,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Right Column: Either full Avatar Studio Customizer OR Match Briefing & DEPLOY CTA
                if (showAvatarStudio) {
                    AvatarStudioPanel(
                        save = save,
                        selectedTab = studioTab,
                        previewGearLevel = previewGearLevel,
                        weaponPose = weaponPose,
                        onSelectTab = { nextTab ->
                            studioTab = nextTab
                            if (nextTab.focusMode == 2) {
                                previewGearLevel = 0
                                studioRenderer.snapFrontForFaceEdit()
                            }
                        },
                        onUpdateAvatar = onUpdateAvatar,
                        onEquipCosmetic = onEquipCosmetic,
                        onSelectGearLevel = { previewGearLevel = it },
                        onSelectPose = { weaponPose = it },
                        onClose = { showAvatarStudio = false }
                    )
                } else {
                    Column(
                        modifier = Modifier.width(210.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Surface(
                            color = SlateArmor.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SlateBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.MilitaryTech, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(17.dp))
                                    Text("SOLO ISLAND ROYALE", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontSize = 13.sp)
                                }
                                Text("30 Players · Metro City & Wildlands", style = MaterialTheme.typography.bodyMedium, color = TextSecondary, fontSize = 11.sp)
                                Text(
                                    "BP ${ProgressionManager.battlePassTier(save.battlePassXp)}/30 · Wins ${save.stats.wins} · K/D ${"%.2f".format(save.stats.kdRatio)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LegendaryAmber,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "WASD / Dual-Thumb · Assist ${if (save.settings.aimAssistEnabled) "ON" else "OFF"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                            Button(
                                onClick = onDeploy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("deploy_play_button")
                                    .border(2.dp, NeonCyan.copy(alpha = glowAlpha), RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonCyan,
                                    contentColor = VoidObsidian
                                )
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Deploy", modifier = Modifier.size(26.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("DEPLOY", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyCharacterMirrorStudio(
    studioRenderer: LobbyStudioRenderer,
    avatar: AvatarProfile,
    shirtRgb: FloatArray,
    tieAccentRgb: FloatArray,
    parachuteRgb: FloatArray,
    gearLevel: Int,
    weaponPose: LobbyWeaponPose,
    cameraFocusMode: Int,
    cameraFramingShiftX: Float,
    modifier: Modifier = Modifier
) {
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(avatar, shirtRgb, tieAccentRgb, parachuteRgb, gearLevel, weaponPose, cameraFocusMode, cameraFramingShiftX) {
        studioRenderer.avatar = avatar
        studioRenderer.shirtRgb = shirtRgb
        studioRenderer.tieAccentRgb = tieAccentRgb
        studioRenderer.parachuteRgb = parachuteRgb
        studioRenderer.previewGearLevel = gearLevel
        studioRenderer.weaponPose = weaponPose
        studioRenderer.cameraFocusMode = cameraFocusMode
        studioRenderer.cameraFramingShiftX = cameraFramingShiftX
    }

    DisposableEffect(lifecycleOwner, glViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glViewRef?.onPause()
        }
    }

    Box(
        modifier = modifier
            .testTag("lobby_3d_mirror_studio")
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    studioRenderer.addOrbitDelta(dragAmount.x * 0.48f, dragAmount.y * 0.14f)
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setEGLConfigChooser(com.example.game.render.MsaaEglConfigChooser())
                    preserveEGLContextOnPause = true
                    setRenderer(studioRenderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun LobbyNavItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    hasBadge: Boolean,
    highlighted: Boolean = false,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (highlighted) NeonCyan.copy(alpha = 0.22f) else SlateArmor.copy(alpha = 0.78f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, if (highlighted) NeonCyan else SlateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (highlighted) NeonCyan else TextPrimary,
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp
                )
            }
            if (hasBadge) {
                Box(modifier = Modifier.size(8.dp).background(PlasmaMagenta, CircleShape))
            }
        }
    }
}

@Composable
fun CurrencyPill(label: String, accent: Color, tag: String) {
    Surface(
        color = SlateArmor.copy(alpha = 0.82f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(modifier = Modifier.size(8.dp).background(accent, CircleShape))
            Text(label, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Text(tag, style = MaterialTheme.typography.labelSmall, color = accent)
        }
    }
}
