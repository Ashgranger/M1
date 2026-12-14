package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.config.WorldConfig
import com.example.game.engine.MatchEngine
import com.example.game.engine.MatchHudState
import com.example.game.engine.MatchPhase
import com.example.game.engine.ScopeMode
import com.example.game.entities.DropPhase
import com.example.game.save.GameSettings
import com.example.game.save.HudButtonLayout
import com.example.ui.theme.BioEmerald
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.LegendaryAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SlateArmor
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.StormViolet
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidObsidian
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun MatchHudOverlay(
    engine: MatchEngine,
    settings: GameSettings,
    showFullMap: Boolean,
    onToggleMap: () -> Unit,
    onPause: () -> Unit
) {
    var hud by remember(engine) { mutableStateOf(engine.hudSnapshot) }

    // Poll throttled immutable snapshot at ~30 Hz without coupling to GL frame rendering
    LaunchedEffect(engine) {
        while (true) {
            hud = engine.hudSnapshot
            delay(32L)
        }
    }

    // 1. Matchmaking "Finding players 14/30" Animated Overlay
    if (hud.phase == MatchPhase.MATCHMAKING) {
        Box(
            modifier = Modifier.fillMaxSize().background(VoidObsidian.copy(alpha = 0.88f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = SlateArmor,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(2.dp, NeonCyan),
                modifier = Modifier.width(360.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = NeonCyan, strokeWidth = 3.dp)
                    Text("FINDING PLAYERS ${hud.matchmakingFound}/30", style = MaterialTheme.typography.headlineMedium, color = NeonCyan)
                    Text("Island: ${hud.timeOfDay.label} · 8 POIs · 7 Storm Stages", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    LinearProgressIndicator(
                        progress = { hud.matchmakingFound / 30f },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = NeonCyan,
                        trackColor = SlateBorder
                    )
                }
            }
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val hPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // --- FULLSCREEN ATMOSPHERIC TINTS (Low-HP vignette, Storm purple tint, Flashbang whiteout) ---
        if (hud.hp < 32f && hud.phase == MatchPhase.ACTIVE) {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.radialGradient(listOf(Color.Transparent, CrimsonDanger.copy(alpha = 0.42f)))
                )
            )
        }
        if (hud.inStorm) {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.radialGradient(listOf(Color.Transparent, StormViolet.copy(alpha = 0.45f)))
                )
            )
        }
        if (hud.flashBlindAlpha > 0.02f) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = hud.flashBlindAlpha * 0.92f)))
        }
        if (hud.lightningFlashAlpha > 0.02f) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFFDCEEFF).copy(alpha = hud.lightningFlashAlpha * 0.28f)))
        }

        // --- FULL-HEIGHT LEFT FLOATING JOYSTICK PAD (Left 44% of screen) + RIGHT TOUCH LOOK PAD (Right 56%) ---
        if (hud.phase == MatchPhase.ACTIVE || hud.phase == MatchPhase.IN_PLANE) {
            if (hud.phase == MatchPhase.ACTIVE) {
                FloatingDynamicJoystick(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(0.44f)
                        .fillMaxHeight()
                        .padding(top = 64.dp),
                    sprintLocked = engine.input.sprintLocked,
                    onMove = { mx, my ->
                        engine.input.moveX = mx
                        engine.input.moveY = my
                    },
                    onSprintLockChange = { locked ->
                        engine.input.sprintLocked = locked
                    }
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.56f)
                    .fillMaxHeight()
                    .pointerInput(engine, density) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var prev = down.position
                            val pxPerDp = density.density.coerceAtLeast(1f)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dxDp = (change.position.x - prev.x) / pxPerDp
                                val dyDp = (change.position.y - prev.y) / pxPerDp
                                prev = change.position
                                // Subtle aim acceleration: ultra-precise slow glide + fast 180° flick
                                val speedDp = sqrt(dxDp * dxDp + dyDp * dyDp)
                                val accel = 0.78f + (speedDp / 26f).coerceAtMost(0.95f)
                                engine.input.addLookDelta(dxDp * 0.0082f * accel, -dyDp * 0.0068f * accel)
                            }
                        }
                    }
            )
        }

        // --- SNIPER / RED-DOT FIRST-PERSON SCOPE & CENTER CROSSHAIR ---
        if (hud.phase == MatchPhase.ACTIVE && hud.dropPhase == DropPhase.LANDED) {
            ScopeAndCrosshairCanvas(hud)
        }

        // --- FLOATING POOLED DAMAGE NUMBERS ---
        hud.floatingDamageNumbers.forEach { d ->
            val col = when {
                d.isHeadshot -> LegendaryAmber
                d.isShield -> NeonCyan
                else -> TextPrimary
            }
            Text(
                text = if (d.isHeadshot) "${d.amount}!" else "${d.amount}",
                style = MaterialTheme.typography.labelLarge,
                color = col.copy(alpha = d.alpha),
                fontSize = if (d.isHeadshot) 16.sp else 13.sp,
                modifier = Modifier.offset {
                    IntOffset((d.normX * wPx - 14f).roundToInt(), (d.normY * hPx - 14f).roundToInt())
                }
            )
        }

        // --- SAFE AREA HUD CHROME ---
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {

            // TOP-LEFT: Pause, FPS, Flashlight (at night), Bush stealth badge
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onPause,
                    modifier = Modifier.size(48.dp).background(SlateArmor.copy(alpha = 0.72f), CircleShape).testTag("hud_pause_button")
                ) {
                    Icon(Icons.Default.Pause, contentDescription = "Pause", tint = TextPrimary)
                }
                if (settings.showFps) {
                    HudChip("${hud.fps} FPS", Color(0xFFE2E8F0))
                }
                if (hud.timeOfDay.isNight) {
                    IconButton(
                        onClick = { engine.input.flashlightPressed.set(true) },
                        modifier = Modifier.size(48.dp).background(
                            if (hud.flashlightOn) LegendaryAmber.copy(alpha = 0.30f) else Color(0x880B1016),
                            CircleShape
                        )
                    ) {
                        Icon(Icons.Default.FlashlightOn, contentDescription = "Flashlight", tint = if (hud.flashlightOn) LegendaryAmber else TextSecondary)
                    }
                }
                if (hud.isHiddenInBush) {
                    HudChip("CONCEALED", BioEmerald)
                }
                if (hud.speedBoostActive) {
                    HudChip("ADRENALINE", LegendaryAmber)
                }
                val weatherAccent = when {
                    hud.rainIntensity > 0.25f -> Color(0xFF93C5FD)
                    hud.fogDensity > 0.28f -> Color(0xFFCBD5E1)
                    hud.windSpeedKmh >= 20 -> LegendaryAmber
                    else -> Color(0xFFD6DCE5)
                }
                HudChip(
                    text = "${hud.weatherLabel} · ${hud.windSpeedKmh} KM/H",
                    accent = weatherAccent,
                    modifier = Modifier.testTag("hud_weather_chip")
                )
            }

            // TOP-CENTER: Compass + Storm Timer + Alive/Kills Counters
            Column(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompassStrip(hud)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    HudChip("ALIVE ${hud.playersAlive}", Color(0xFFF8FAFC))
                    HudChip("KILLS ${hud.kills}", LegendaryAmber)
                    HudChip(
                        text = "ZONE ${hud.stormStage} ${if (hud.stormShrinking) "SHRINK" else "WAIT"} ${hud.stormTimerSec}s",
                        accent = if (hud.inStorm || hud.stormShrinking) Color(0xFF60A5FA) else Color(0xFFE2E8F0)
                    )
                }
                hud.killStreakText?.let { streak ->
                    Surface(color = PlasmaMagenta.copy(alpha = 0.85f), shape = RoundedCornerShape(8.dp)) {
                        Text(streak, style = MaterialTheme.typography.headlineMedium, color = TextPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp))
                    }
                }
                hud.airdropBannerText?.let { dropTxt ->
                    Surface(color = LegendaryAmber.copy(alpha = 0.88f), shape = RoundedCornerShape(8.dp)) {
                        Text(dropTxt, style = MaterialTheme.typography.labelLarge, color = VoidObsidian, modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp))
                    }
                }
            }

            // TOP-RIGHT: Tappable Circular Minimap + Kill Feed
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniMapWidget(hud = hud, onClick = onToggleMap)
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    hud.killFeed.take(4).forEach { kf ->
                        Surface(
                            color = if (kf.involvesHuman) PlasmaMagenta.copy(alpha = 0.35f) else VoidObsidian.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "${kf.killer} [${kf.weaponName}${if (kf.isHeadshot) " HS" else ""}] ${kf.victim}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (kf.involvesHuman) LegendaryAmber else TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // PLANE JUMP CTA or ALTITUDE READOUT
            if (hud.dropPhase == DropPhase.IN_PLANE && hud.phase == MatchPhase.IN_PLANE) {
                Button(
                    onClick = { engine.input.planeJumpPressed.set(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = VoidObsidian),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 32.dp)
                        .height(54.dp)
                        .testTag("plane_jump_button")
                ) {
                    Text("JUMP FROM PLANE", style = MaterialTheme.typography.headlineMedium)
                }
            } else if (hud.dropPhase == DropPhase.FREEFALL || hud.dropPhase == DropPhase.PARACHUTE) {
                HudChip(
                    "${if (hud.dropPhase == DropPhase.PARACHUTE) "PARACHUTE" else "FREEFALL"} · ALT ${hud.altitudeMeters}m",
                    NeonCyan,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp)
                )
            }

            // HEALING CHANNEL PROGRESS RING
            hud.healingLabel?.let { hLabel ->
                Surface(
                    color = SlateArmor.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BioEmerald),
                    modifier = Modifier.align(Alignment.Center).offset(y = 58.dp)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(progress = { hud.healingProgress }, color = BioEmerald, modifier = Modifier.size(20.dp), strokeWidth = 3.dp)
                        Text("USING $hLabel...", style = MaterialTheme.typography.labelMedium, color = BioEmerald)
                    }
                }
            }

            // SPECTATE MODE BAR (with Cycle Bot + Skip to Results)
            if (hud.phase == MatchPhase.SPECTATING) {
                Surface(
                    color = SlateArmor.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, PlasmaMagenta),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = "Spectating", tint = PlasmaMagenta)
                        Column {
                            Text("SPECTATING: ${hud.spectateTargetName ?: "BOT"}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("HP ${hud.spectateTargetHp.toInt()} · ${hud.playersAlive} ALIVE", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        Button(
                            onClick = { engine.input.spectateNextPressed.set(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = SlateBorder, contentColor = TextPrimary)
                        ) { Text("NEXT", style = MaterialTheme.typography.labelMedium) }
                        Button(
                            onClick = { engine.skipSpectateToResults() },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = VoidObsidian),
                            modifier = Modifier.testTag("spectate_skip_button")
                        ) { Text("SKIP TO RESULTS", style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }

            // BOTTOM-CENTER: HP / Shield / Stamina / Armor + 5 Weapon Slots
            if (hud.phase == MatchPhase.ACTIVE) {
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Interact Loot / Airdrop banner (or Nearby Vehicle boarding prompt)
                    val promptText = hud.interactPrompt
                    if (promptText != null) {
                        Surface(
                            color = LegendaryAmber.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .testTag("interact_loot_prompt")
                                .clickable { engine.input.pickupPressed.set(true) }
                        ) {
                            Text(promptText, style = MaterialTheme.typography.labelLarge, color = VoidObsidian, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    } else {
                        val vehiclePrompt = hud.nearbyVehiclePrompt
                        if (!hud.inVehicle && vehiclePrompt != null) {
                            val isBoatPrompt = hud.nearbyVehicleButtonLabel == "BOAT"
                            val promptBg = if (isBoatPrompt) NeonCyan.copy(alpha = 0.92f) else LegendaryAmber.copy(alpha = 0.92f)
                            Surface(
                                color = promptBg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .testTag("nearby_vehicle_prompt")
                                    .clickable { engine.input.vehicleOrMeleePressed.set(true) }
                            ) {
                                Text(
                                    text = vehiclePrompt,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = VoidObsidian,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Frosted Tactical Cockpit Telemetry Strip when driving / piloting
                    if (hud.inVehicle) {
                        val accentCol = if (hud.vehicleIsBoat) NeonCyan else LegendaryAmber
                        val hpFrac = (hud.vehicleHp / hud.vehicleMaxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val boostFrac = (hud.vehicleBoost / 100f).coerceIn(0f, 1f)
                        val hpColor = when {
                            hpFrac < 0.35f -> CrimsonDanger
                            hud.vehicleIsBoat -> NeonCyan
                            else -> BioEmerald
                        }
                        Surface(
                            color = Color(0xB80A0F14),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                width = if (hud.vehicleBoosting) 1.4.dp else 0.9.dp,
                                color = if (hud.vehicleBoosting) accentCol else accentCol.copy(alpha = 0.48f)
                            ),
                            modifier = Modifier.width(264.dp).testTag("vehicle_telemetry_panel")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = hud.vehicleName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accentCol
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (hud.vehicleBoosting) {
                                            Text(
                                                text = "TURBO",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Black,
                                                color = if (hud.vehicleIsBoat) Color(0xFF7DD3FC) else Color(0xFFFDE047)
                                            )
                                        }
                                        Text(
                                            text = "${hud.vehicleSpeedKmh} KM/H",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Black,
                                            color = Color(0xFFF8FAFC)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${if (hud.vehicleIsBoat) "HULL" else "CHASSIS"} ${hud.vehicleHp.toInt()}/${hud.vehicleMaxHp.toInt()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        color = if (hpFrac < 0.35f) CrimsonDanger else Color(0xFFCBD5E1)
                                    )
                                    Text(
                                        text = "BOOST ${hud.vehicleBoost.toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        color = if (hud.vehicleBoosting) accentCol else Color(0xFF94A3B8)
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { hpFrac },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = hpColor,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                                LinearProgressIndicator(
                                    progress = { boostFrac },
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                                    color = if (hud.vehicleBoosting) Color(0xFFFDE047) else accentCol,
                                    trackColor = Color.White.copy(alpha = 0.12f)
                                )
                            }
                        }
                    }

                    // Shield, HP & Stamina Bars (clean tactical frosted glass)
                    Surface(
                        color = Color(0x960A0F14),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.width(264.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("ARMOR ${hud.shield.toInt()}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF93C5FD))
                                Text("HP ${hud.hp.toInt()}", style = MaterialTheme.typography.labelSmall, color = if (hud.hp < 35f) CrimsonDanger else Color(0xFFF8FAFC))
                                Text("V${hud.armorLevel} H${hud.helmetLevel} B${hud.backpackLevel}", style = MaterialTheme.typography.labelSmall, color = LegendaryAmber)
                            }
                            LinearProgressIndicator(
                                progress = { hud.shield / WorldConfig.MAX_SHIELD },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                color = Color(0xFF60A5FA), trackColor = Color.White.copy(alpha = 0.12f)
                            )
                            LinearProgressIndicator(
                                progress = { hud.hp / WorldConfig.MAX_HP },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(2.dp)),
                                color = if (hud.hp < 35f) CrimsonDanger else Color(0xFFE5E7EB), trackColor = Color.White.copy(alpha = 0.14f)
                            )
                            LinearProgressIndicator(
                                progress = { hud.stamina / WorldConfig.MAX_STAMINA },
                                modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp)),
                                color = LegendaryAmber, trackColor = Color.White.copy(alpha = 0.10f)
                            )
                        }
                    }

                    // 5 Weapon Slots (sleek tactical dark glass)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        hud.slots.forEach { slot ->
                            val selected = slot.slotIndex == hud.activeSlot
                            val borderCol = if (selected) LegendaryAmber else Color.White.copy(alpha = 0.18f)
                            Surface(
                                color = if (selected) Color(0xC2141C24) else Color(0x8A0A0F14),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(if (selected) 1.5.dp else 0.8.dp, borderCol),
                                modifier = Modifier
                                    .width(66.dp)
                                    .height(48.dp)
                                    .clickable { engine.input.selectSlot.set(slot.slotIndex) }
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(4.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = slot.weaponClass?.displayName?.split(" ")?.lastOrNull() ?: "${slot.slotIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else (slot.rarity?.color ?: TextSecondary),
                                        maxLines = 1
                                    )
                                    if (slot.weaponClass != null) {
                                        Text("${slot.magAmmo}/${slot.reserveAmmo}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFD6DCE5), fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- CUSTOM-POSITIONED MULTI-TOUCH ACTION BUTTONS (from Edit HUD layout) ---
        if (hud.phase == MatchPhase.ACTIVE && hud.dropPhase == DropPhase.LANDED) {
            val layout = settings.hudLayout.ifEmpty { GameSettings.defaultHudLayout() }

            @Composable
            fun placedBtn(
                key: String, label: String, accent: Color, active: Boolean = false,
                holdMode: Boolean = false, dragToLook: Boolean = false,
                onHold: ((Boolean) -> Unit)? = null, onClick: (() -> Unit)? = null
            ) {
                val lay: HudButtonLayout = layout[key] ?: return
                val szDp = (54f * lay.scale).dp.coerceAtLeast(48.dp)
                val szPx = with(density) { szDp.toPx() }
                Surface(
                    color = if (active) accent.copy(alpha = 0.42f) else Color(0x780A0F14),
                    shape = CircleShape,
                    border = BorderStroke(
                        if (key == "fire") 1.8.dp else 1.1.dp,
                        if (active) accent.copy(alpha = 0.95f) else accent.copy(alpha = 0.52f)
                    ),
                    modifier = Modifier
                        .offset { IntOffset((lay.xFrac * wPx - szPx * 0.5f).roundToInt(), (lay.yFrac * hPx - szPx * 0.5f).roundToInt()) }
                        .size(szDp)
                        .testTag("hud_btn_$key")
                        .then(
                            if (holdMode && onHold != null) {
                                Modifier.pointerInput(key, density) {
                                    awaitEachGesture {
                                        val d = awaitFirstDown(requireUnconsumed = false)
                                        var prev = d.position
                                        val pxPerDp = density.density.coerceAtLeast(1f)
                                        onHold(true)
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                                            if (!ch.pressed) break
                                            if (dragToLook) {
                                                val dxDp = (ch.position.x - prev.x) / pxPerDp
                                                val dyDp = (ch.position.y - prev.y) / pxPerDp
                                                prev = ch.position
                                                if (dxDp != 0f || dyDp != 0f) {
                                                    val speedDp = sqrt(dxDp * dxDp + dyDp * dyDp)
                                                    val accel = 0.78f + (speedDp / 26f).coerceAtMost(0.95f)
                                                    engine.input.addLookDelta(dxDp * 0.0082f * accel, -dyDp * 0.0068f * accel)
                                                }
                                            }
                                        }
                                        onHold(false)
                                    }
                                }
                            } else {
                                Modifier.clickable { onClick?.invoke() }
                            }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // FIRE supports hold + simultaneous thumb-drag aiming (pro mobile shooter standard!)
            placedBtn("fire", "FIRE", Color(0xFFEF4444), active = engine.input.fireHeld, holdMode = true, dragToLook = true, onHold = { engine.input.fireHeld = it })
            // ADS / Scope toggles smoothly with a single tap so 2-thumb players can scope + aim + shoot effortlessly
            val aimBtnLabel = if (hud.scopeMode != ScopeMode.NONE) {
                hud.scopeMode.label
            } else {
                "${hud.selectedScopeTier.coerceAtMost(hud.maxScopeTier)}X"
            }
            placedBtn("aim", aimBtnLabel, LegendaryAmber, active = hud.scopeMode != ScopeMode.NONE) {
                engine.input.aimHeld = !engine.input.aimHeld
                if (!engine.input.aimHeld) {
                    engine.input.holdBreathHeld = false
                }
            }
            placedBtn("jump", "JUMP", Color(0xFFE2E8F0)) { engine.input.jumpPressed.set(true) }
            placedBtn("crouch", if (hud.isCrouching) "STAND" else "CROUCH", Color(0xFFCBD5E1), active = hud.isCrouching) { engine.input.crouchPressed.set(true) }
            placedBtn("reload", if (hud.reloading) "..." else "RLD", LegendaryAmber) { engine.input.reloadPressed.set(true) }
            if (hud.interactPrompt != null) {
                placedBtn("pickup", "LOOT", LegendaryAmber, active = true) { engine.input.pickupPressed.set(true) }
            }
            placedBtn("grenade", "${hud.selectedGrenade.name.take(3)} ${hud.grenadeCount}", Color(0xFFF59E0B)) { engine.input.grenadePressed.set(true) }
            placedBtn("heal", "MED ${hud.availableHealCount}", BioEmerald) { engine.input.healPressed.set(true) }
            if (hud.inVehicle) {
                val boostAccent = if (hud.vehicleIsBoat) NeonCyan else LegendaryAmber
                placedBtn(
                    key = "sprint",
                    label = "BOOST",
                    accent = boostAccent,
                    active = hud.vehicleBoosting || engine.input.sprintHeld,
                    holdMode = true,
                    onHold = { engine.input.sprintHeld = it }
                )
            } else {
                placedBtn("sprint", "RUN", Color(0xFFE2E8F0), active = engine.input.sprintLocked) {
                    engine.input.sprintLocked = !engine.input.sprintLocked
                }
            }
            if (hud.canEnterVehicle || hud.inVehicle) {
                val isBoatAction = if (hud.inVehicle) hud.vehicleIsBoat else (hud.nearbyVehicleButtonLabel == "BOAT")
                val vehicleBtnAccent = if (isBoatAction) NeonCyan else LegendaryAmber
                val vehicleBtnLabel = if (hud.inVehicle) "EXIT" else hud.nearbyVehicleButtonLabel
                placedBtn("vehicle", vehicleBtnLabel, vehicleBtnAccent, active = hud.inVehicle) {
                    engine.input.vehicleOrMeleePressed.set(true)
                }
            }

            // --- TACTICAL OPTICS CONTROLS (Magnification 1X/2X/4X/8X + Rangefinder Telemetry + Hold Breath) ---
            if (hud.scopeMode != ScopeMode.NONE) {
                val availableTiers = listOf(8, 4, 2, 1).filter { it <= hud.maxScopeTier }
                if (availableTiers.size > 1) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(end = 10.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        availableTiers.forEach { tier ->
                            val isSelected = hud.scopeMode.zoomTier == tier
                            Surface(
                                color = if (isSelected) NeonCyan.copy(alpha = 0.88f) else VoidObsidian.copy(alpha = 0.76f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) Color.White else NeonCyan.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("scope_tier_${tier}x")
                                    .clickable { engine.setPreferredScopeTier(tier) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${tier}X",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) VoidObsidian else TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Hold-Breath Stabilizer Button (for 4X ACOG & 8X Ballistic Scopes)
                if (hud.scopeMode == ScopeMode.SCOPE_4X || hud.scopeMode == ScopeMode.SCOPE_8X) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(start = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Surface(
                            color = if (hud.holdingBreath) BioEmerald.copy(alpha = 0.78f) else VoidObsidian.copy(alpha = 0.74f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (hud.holdingBreath) 2.dp else 1.2.dp,
                                color = if (hud.holdingBreath) Color.White else BioEmerald.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier
                                .size(width = 76.dp, height = 52.dp)
                                .testTag("scope_hold_breath_btn")
                                .pointerInput(engine) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        engine.input.holdBreathHeld = true
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!ch.pressed) break
                                        }
                                        engine.input.holdBreathHeld = false
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(4.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (hud.holdingBreath) "STEADY" else "BREATH",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hud.holdingBreath) VoidObsidian else BioEmerald
                                )
                                Spacer(Modifier.height(3.dp))
                                LinearProgressIndicator(
                                    progress = { hud.breathStamina.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(0.86f).height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = if (hud.holdingBreath) VoidObsidian else BioEmerald,
                                    trackColor = SlateBorder
                                )
                            }
                        }
                    }
                }

                // Live Optical Laser Rangefinder + Crosswind Telemetry Strip
                Surface(
                    color = VoidObsidian.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 104.dp)
                        .testTag("scope_telemetry_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = hud.scopeMode.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan
                        )
                        Text(
                            text = if (hud.scopeRangeMeters > 0) "${hud.scopeRangeMeters}m" else "---m",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "WIND ${hud.windSpeedKmh} km/h",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hud.windSpeedKmh >= 18) LegendaryAmber else TextSecondary
                        )
                        if (hud.holdingBreath) {
                            Text(
                                text = "STEADY",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BioEmerald
                            )
                        }
                    }
                }
            }
        }

        // --- FULL-SCREEN PUBG A1-H8 GRID TACTICAL MAP WITH TAP-TO-PIN WAYPOINT ---
        if (showFullMap) {
            FullTacticalMapModal(
                hud = hud,
                onSetWaypoint = { wx, wz -> engine.setWaypoint(wx, wz) },
                onClearWaypoint = { engine.clearWaypoint() },
                onClose = onToggleMap
            )
        }
    }
}

@Composable
private fun FloatingDynamicJoystick(
    modifier: Modifier = Modifier,
    sprintLocked: Boolean,
    onMove: (Float, Float) -> Unit,
    onSprintLockChange: (Boolean) -> Unit
) {
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { 56.dp.toPx() }
    val knobRadiusPx = with(density) { 21.dp.toPx() }
    val sprintThresholdPx = maxRadiusPx * 1.32f

    var active by remember { mutableStateOf(false) }
    var originX by remember { mutableFloatStateOf(0f) }
    var originY by remember { mutableFloatStateOf(0f) }
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var hoveringSprintLock by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .testTag("floating_dynamic_joystick")
            .pointerInput(maxRadiusPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    active = true
                    originX = down.position.x
                    originY = down.position.y
                    knobX = 0f
                    knobY = 0f
                    hoveringSprintLock = false
                    onSprintLockChange(false)

                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            active = false
                            if (hoveringSprintLock) {
                                onSprintLockChange(true)
                                onMove(0f, 1f)
                            } else {
                                onMove(0f, 0f)
                            }
                            knobX = 0f
                            knobY = 0f
                            hoveringSprintLock = false
                            break
                        }
                        val dx = ch.position.x - originX
                        val dy = ch.position.y - originY
                        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.01f)
                        val clamped = len.coerceAtMost(maxRadiusPx)
                        knobX = (dx / len) * clamped
                        knobY = (dy / len) * clamped

                        // Smooth 10% inner deadzone + precision response curve
                        val rawMag = (clamped / maxRadiusPx).coerceIn(0f, 1f)
                        val curvedMag = if (rawMag < 0.10f) 0f else {
                            val t = (rawMag - 0.10f) / 0.90f
                            0.55f * t + 0.45f * t * t
                        }
                        val nx = (dx / len) * curvedMag
                        val ny = (-dy / len) * curvedMag
                        hoveringSprintLock = (-dy > sprintThresholdPx && kotlin.math.abs(dx) < maxRadiusPx * 0.65f)
                        onMove(nx, ny)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseCenter = if (active) {
                Offset(originX, originY)
            } else {
                Offset(
                    x = (size.width * 0.30f).coerceIn(maxRadiusPx + 18f, size.width - maxRadiusPx),
                    y = (size.height * 0.74f).coerceIn(maxRadiusPx, size.height - maxRadiusPx - 18f)
                )
            }
            val alphaMult = if (active) 1.0f else 0.44f
            // Outer tactical base ring
            drawCircle(VoidObsidian.copy(alpha = 0.36f * alphaMult), radius = maxRadiusPx, center = baseCenter)
            drawCircle(Color.White.copy(alpha = 0.42f * alphaMult), radius = maxRadiusPx, center = baseCenter, style = Stroke(2.2f))
            // Cardinal tick marks
            val tickLen = 7f
            drawLine(Color.White.copy(alpha = 0.35f * alphaMult), Offset(baseCenter.x, baseCenter.y - maxRadiusPx), Offset(baseCenter.x, baseCenter.y - maxRadiusPx + tickLen), 2f)
            drawLine(Color.White.copy(alpha = 0.35f * alphaMult), Offset(baseCenter.x, baseCenter.y + maxRadiusPx - tickLen), Offset(baseCenter.x, baseCenter.y + maxRadiusPx), 2f)
            drawLine(Color.White.copy(alpha = 0.35f * alphaMult), Offset(baseCenter.x - maxRadiusPx, baseCenter.y), Offset(baseCenter.x - maxRadiusPx + tickLen, baseCenter.y), 2f)
            drawLine(Color.White.copy(alpha = 0.35f * alphaMult), Offset(baseCenter.x + maxRadiusPx - tickLen, baseCenter.y), Offset(baseCenter.x + maxRadiusPx, baseCenter.y), 2f)

            // Auto-Sprint lock target above the ring when pushing upward
            if (active || sprintLocked) {
                val sprintCenter = Offset(baseCenter.x, baseCenter.y - sprintThresholdPx)
                val sprintCol = if (hoveringSprintLock || sprintLocked) LegendaryAmber else Color.White.copy(alpha = 0.55f)
                drawCircle(
                    if (hoveringSprintLock || sprintLocked) LegendaryAmber.copy(alpha = 0.35f) else VoidObsidian.copy(alpha = 0.45f),
                    radius = 16.dp.toPx(),
                    center = sprintCenter
                )
                drawCircle(sprintCol, radius = 16.dp.toPx(), center = sprintCenter, style = Stroke(2.0f))
            }

            // Thumbstick knob
            val knobCenter = if (active) {
                Offset(baseCenter.x + knobX, baseCenter.y + knobY)
            } else if (sprintLocked) {
                Offset(baseCenter.x, baseCenter.y - maxRadiusPx * 0.85f)
            } else {
                baseCenter
            }
            drawCircle(
                color = if (hoveringSprintLock || sprintLocked) LegendaryAmber.copy(alpha = 0.85f) else NeonCyan.copy(alpha = 0.78f * alphaMult),
                radius = knobRadiusPx,
                center = knobCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f * alphaMult),
                radius = knobRadiusPx * 0.45f,
                center = knobCenter
            )
        }
    }
}

@Composable
private fun ScopeAndCrosshairCanvas(hud: MatchHudState) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        // Directional Damage Arc Indicators
        hud.damageIndicators.forEach { ind ->
            val deg = Math.toDegrees(ind.angleRad.toDouble()).toFloat() - 90f
            drawArc(
                color = CrimsonDanger.copy(alpha = ind.alpha * 0.85f),
                startAngle = deg - 18f,
                sweepAngle = 36f,
                useCenter = false,
                topLeft = Offset(cx - 88f, cy - 88f),
                size = androidx.compose.ui.geometry.Size(176f, 176f),
                style = Stroke(width = 8f)
            )
        }

        when (hud.scopeMode) {
            ScopeMode.SCOPE_8X -> {
                val r = size.minDimension * 0.44f
                val center = Offset(cx, cy)

                // Anti-reflective sapphire lens coating & edge vignette
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x0B38BDF8),
                        0.72f to Color(0x180A1624),
                        0.92f to Color(0x8204070C),
                        1.0f to Color(0xF6020408),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )

                // Matte-black sniper optic exterior mask
                drawCircle(
                    color = Color(0xF8020407),
                    radius = size.maxDimension,
                    center = center,
                    style = Stroke(width = (size.maxDimension - r) * 2f)
                )

                // Machined gunmetal ocular ring + inner optical rim sheen
                drawCircle(Color(0xFF1F2937), radius = r + 5f, center = center, style = Stroke(10f))
                drawCircle(Color(0xFF0A0E14), radius = r, center = center, style = Stroke(3.5f))
                drawCircle(NeonCyan.copy(alpha = 0.30f), radius = r - 3f, center = center, style = Stroke(1.5f))

                // Heavy outer duplex stadia posts
                val duplexStart = r * 0.46f
                val postColor = Color(0xF0070B11)
                drawLine(postColor, Offset(cx - r, cy), Offset(cx - duplexStart, cy), 4.8f)
                drawLine(postColor, Offset(cx + duplexStart, cy), Offset(cx + r, cy), 4.8f)
                drawLine(postColor, Offset(cx, cy + duplexStart), Offset(cx, cy + r), 4.8f)
                drawLine(postColor, Offset(cx, cy - r), Offset(cx, cy - duplexStart * 1.12f), 3.4f)

                // Fine etched mil-dot hairlines
                val wireColor = Color(0xDF0A111B)
                drawLine(wireColor, Offset(cx - duplexStart, cy), Offset(cx + duplexStart, cy), 1.35f)
                drawLine(wireColor, Offset(cx, cy - duplexStart * 1.12f), Offset(cx, cy + duplexStart), 1.35f)

                // Calibrated Mil-Dot Windage & Ballistic Drop Compensation (100m - 600m)
                val step = r * 0.082f
                for (i in 1..5) {
                    val d = step * i
                    val hTick = if (i % 2 == 0) 6.5f else 3.8f
                    drawLine(wireColor, Offset(cx - d, cy - hTick), Offset(cx - d, cy + hTick), 1.4f)
                    drawLine(wireColor, Offset(cx + d, cy - hTick), Offset(cx + d, cy + hTick), 1.4f)
                    drawCircle(wireColor, radius = 1.9f, center = Offset(cx - d, cy))
                    drawCircle(wireColor, radius = 1.9f, center = Offset(cx + d, cy))

                    // Progressive BDC horizontal drop holdover bars
                    val dropW = 4.8f + i * 2.3f
                    drawLine(wireColor, Offset(cx - dropW, cy + d), Offset(cx + dropW, cy + d), 1.65f)
                    drawCircle(wireColor, radius = 1.8f, center = Offset(cx, cy + d))
                    if (i <= 2) {
                        drawLine(wireColor, Offset(cx - 3.8f, cy - d), Offset(cx + 3.8f, cy - d), 1.3f)
                    }
                }

                // Stadia Rangefinder Curve (Bottom-Left Optical Quadrant)
                val rfBaseX = cx - r * 0.56f
                val rfBaseY = cy + r * 0.42f
                val rfW = r * 0.28f
                drawLine(Color(0xAA38BDF8), Offset(rfBaseX, rfBaseY), Offset(rfBaseX + rfW, rfBaseY), 1.4f)
                val stadiaPath = Path().apply {
                    moveTo(rfBaseX, rfBaseY - r * 0.16f)
                    quadraticTo(rfBaseX + rfW * 0.45f, rfBaseY - r * 0.05f, rfBaseX + rfW, rfBaseY - r * 0.03f)
                }
                drawPath(stadiaPath, Color(0xAA38BDF8), style = Stroke(1.4f))

                // Illuminated Ballistic Center Micro-Dot (Turns emerald-ringed when breath is steady)
                val dotHalo = if (hud.holdingBreath) BioEmerald.copy(alpha = 0.42f) else CrimsonDanger.copy(alpha = 0.35f)
                drawCircle(dotHalo, radius = 6.8f, center = center)
                drawCircle(CrimsonDanger, radius = 2.3f, center = center)
            }
            ScopeMode.SCOPE_4X -> {
                val r = size.minDimension * 0.37f
                val center = Offset(cx, cy)

                // ACOG 4x optical lens tint + dark peripheral vignette
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x0A22D3EE),
                        0.76f to Color(0x160C1826),
                        0.94f to Color(0x7005080D),
                        1.0f to Color(0xE8030509),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )
                drawCircle(
                    color = Color(0xDA04060A),
                    radius = size.maxDimension,
                    center = center,
                    style = Stroke(width = (size.maxDimension - r) * 2f)
                )

                // Machined 4x ACOG bezel rings
                drawCircle(Color(0xFF1E293B), radius = r + 5f, center = center, style = Stroke(11f))
                drawCircle(Color(0xFF0F172A), radius = r, center = center, style = Stroke(3.2f))
                drawCircle(LegendaryAmber.copy(alpha = 0.25f), radius = r - 2.5f, center = center, style = Stroke(1.3f))

                // Tactical ACOG Horizontal Posts & Vertical BDC Drop Ladder
                val postCol = Color(0xE00A1018)
                val innerGap = r * 0.16f
                drawLine(postCol, Offset(cx - r * 0.86f, cy), Offset(cx - innerGap, cy), 3.0f)
                drawLine(postCol, Offset(cx + innerGap, cy), Offset(cx + r * 0.86f, cy), 3.0f)
                drawLine(postCol, Offset(cx, cy + r * 0.08f), Offset(cx, cy + r * 0.80f), 1.9f)

                // Calibrated 200m / 300m / 400m / 500m BDC shoulder-width drop bars
                val bdcStep = r * 0.115f
                for (i in 1..4) {
                    val yDrop = cy + bdcStep * i
                    val halfW = (18f - i * 2.8f).coerceAtLeast(5f)
                    drawLine(postCol, Offset(cx - halfW, yDrop), Offset(cx + halfW, yDrop), 2.1f)
                }
                // Horizontal windage ticks
                for (i in 1..2) {
                    val xOff = innerGap + i * r * 0.14f
                    drawLine(postCol, Offset(cx - xOff, cy - 5f), Offset(cx - xOff, cy + 5f), 1.8f)
                    drawLine(postCol, Offset(cx + xOff, cy - 5f), Offset(cx + xOff, cy + 5f), 1.8f)
                }

                // Illuminated ACOG Fiber-Optic Tactical Chevron
                val chevCol = if (hud.holdingBreath) BioEmerald else CrimsonDanger
                val chevW = 10.5f
                val chevH = 10.0f
                val chevPath = Path().apply {
                    moveTo(cx - chevW, cy + chevH)
                    lineTo(cx, cy)
                    lineTo(cx + chevW, cy + chevH)
                }
                drawPath(chevPath, chevCol.copy(alpha = 0.32f), style = Stroke(width = 6.2f))
                drawPath(chevPath, chevCol, style = Stroke(width = 2.4f))
                drawCircle(Color(0xFFFFE4E6), radius = 1.8f, center = center)
            }
            ScopeMode.SCOPE_2X -> {
                val r = size.minDimension * 0.255f
                val center = Offset(cx, cy)

                // Compact 2x Tactical Optical Magnifier Lens (preserves wide peripheral awareness)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x0B10B981),
                        0.82f to Color(0x160B1D26),
                        1.0f to Color(0x64060A10),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )
                drawCircle(Color(0xDD111827), radius = r + 5f, center = center, style = Stroke(11f))
                drawCircle(Color(0xAA334155), radius = r + 10f, center = center, style = Stroke(2.2f))
                drawCircle(BioEmerald.copy(alpha = 0.30f), radius = r - 1.5f, center = center, style = Stroke(1.4f))

                // Outer cardinal framing posts
                val postCol = Color(0xCC0D141F)
                drawLine(postCol, Offset(cx - r * 0.92f, cy), Offset(cx - r * 0.36f, cy), 3.0f)
                drawLine(postCol, Offset(cx + r * 0.36f, cy), Offset(cx + r * 0.92f, cy), 3.0f)
                drawLine(postCol, Offset(cx, cy + r * 0.34f), Offset(cx, cy + r * 0.92f), 2.6f)

                // Illuminated 2x Emerald/Cyan Ring + BDC Drop Dots + Center Dot
                val retCol = BioEmerald
                val ringR = 24f
                drawCircle(retCol.copy(alpha = 0.24f), radius = ringR, center = center, style = Stroke(4.2f))
                drawCircle(retCol.copy(alpha = 0.90f), radius = ringR, center = center, style = Stroke(1.8f))
                drawLine(retCol, Offset(cx - ringR - 8f, cy), Offset(cx - ringR + 4f, cy), 2.0f)
                drawLine(retCol, Offset(cx + ringR - 4f, cy), Offset(cx + ringR + 8f, cy), 2.0f)
                drawLine(retCol, Offset(cx, cy - ringR - 8f), Offset(cx, cy - ringR + 4f), 2.0f)
                // 200m & 300m drop ticks inside 2x optic
                drawCircle(retCol.copy(alpha = 0.92f), radius = 2.0f, center = Offset(cx, cy + ringR * 0.55f))
                drawCircle(retCol.copy(alpha = 0.85f), radius = 1.8f, center = Offset(cx, cy + ringR * 1.15f))
                drawCircle(retCol.copy(alpha = 0.35f), radius = 6.0f, center = center)
                drawCircle(Color(0xFFD1FAE5), radius = 2.4f, center = center)
            }
            ScopeMode.HOLO_1X -> {
                val center = Offset(cx, cy)
                val housingR = size.minDimension * 0.175f

                // Holographic Reflex Sight Outer Machined Aluminum Bezel
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x0A22D3EE),
                        0.82f to Color(0x140E7490),
                        1.0f to Color(0x45090D14),
                        center = center,
                        radius = housingR
                    ),
                    radius = housingR,
                    center = center
                )
                drawCircle(Color(0xCC11161E), radius = housingR + 4f, center = center, style = Stroke(9f))
                drawCircle(Color(0xAA2D3748), radius = housingR + 8f, center = center, style = Stroke(2.2f))
                drawCircle(NeonCyan.copy(alpha = 0.22f), radius = housingR - 1f, center = center, style = Stroke(1.2f))

                // Crisp EOTech-Style Holographic Reticle Ring + 4 Cardinal Stadia Ticks + Center Dot
                val retR = 26f
                val reticleCol = Color(0xFFF43F5E)
                drawCircle(reticleCol.copy(alpha = 0.22f), radius = retR, center = center, style = Stroke(4.5f))
                drawCircle(reticleCol.copy(alpha = 0.88f), radius = retR, center = center, style = Stroke(1.8f))
                val tick = 7f
                drawLine(reticleCol, Offset(cx - retR - tick, cy), Offset(cx - retR + 3f, cy), 2.0f)
                drawLine(reticleCol, Offset(cx + retR - 3f, cy), Offset(cx + retR + tick, cy), 2.0f)
                drawLine(reticleCol, Offset(cx, cy - retR - tick), Offset(cx, cy - retR + 3f), 2.0f)
                drawLine(reticleCol, Offset(cx, cy + retR - 3f), Offset(cx, cy + retR + tick), 2.0f)
                drawCircle(reticleCol.copy(alpha = 0.35f), radius = 6.5f, center = center)
                drawCircle(Color(0xFFFFE4E6), radius = 2.6f, center = center)
            }
            ScopeMode.NONE -> {
                val gap = 8f + hud.recoilBloomNorm.coerceIn(0f, 1.5f) * 16f
                val arm = 12f
                val shadow = Color(0xAA000000)
                val bright = Color(0xF2F8FAFC)
                // Dark crisp outline pass so crosshair stays readable over bright snow/sand/sky/fog
                drawLine(shadow, Offset(cx - gap - arm - 1f, cy), Offset(cx - gap + 1f, cy), 4.2f)
                drawLine(shadow, Offset(cx + gap - 1f, cy), Offset(cx + gap + arm + 1f, cy), 4.2f)
                drawLine(shadow, Offset(cx, cy - gap - arm - 1f), Offset(cx, cy - gap + 1f), 4.2f)
                drawLine(shadow, Offset(cx, cy + gap - 1f), Offset(cx, cy + gap + arm + 1f), 4.2f)
                drawCircle(shadow, radius = 3.0f, center = Offset(cx, cy))
                // High-contrast crisp center reticle
                drawLine(bright, Offset(cx - gap - arm, cy), Offset(cx - gap, cy), 2.0f)
                drawLine(bright, Offset(cx + gap, cy), Offset(cx + gap + arm, cy), 2.0f)
                drawLine(bright, Offset(cx, cy - gap - arm), Offset(cx, cy - gap), 2.0f)
                drawLine(bright, Offset(cx, cy + gap), Offset(cx, cy + gap + arm), 2.0f)
                drawCircle(NeonCyan, radius = 1.8f, center = Offset(cx, cy))
            }
        }

        // Hit Marker X (White body / Gold headshot)
        if (hud.hitMarkerAlpha > 0.05f) {
            val hmCol = (if (hud.hitMarkerHeadshot) LegendaryAmber else Color.White).copy(alpha = hud.hitMarkerAlpha)
            val d1 = 6f; val d2 = 16f
            drawLine(hmCol, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), 3f)
            drawLine(hmCol, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), 3f)
            drawLine(hmCol, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), 3f)
            drawLine(hmCol, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), 3f)
        }
    }
}

@Composable
private fun CompassStrip(hud: MatchHudState) {
    // Clockwise compass bearing: turning RIGHT decreases yaw -> increases bearing N(0)->E(90)->S(180)->W(270)
    val deg = (((-Math.toDegrees(hud.playerYawRad.toDouble())).toInt() % 360) + 360) % 360
    val cardinal = when {
        deg in 338..360 || deg in 0..22 -> "N"
        deg in 23..67 -> "NE"
        deg in 68..112 -> "E"
        deg in 113..157 -> "SE"
        deg in 158..202 -> "S"
        deg in 203..247 -> "SW"
        deg in 248..292 -> "W"
        else -> "NW"
    }
    val pinInfo = if (hud.waypointX != null && hud.waypointZ != null) {
        val dx = hud.waypointX - hud.playerX
        val dz = hud.waypointZ - hud.playerZ
        val distM = sqrt(dx * dx + dz * dz).toInt()
        val pinDeg = (((-Math.toDegrees(kotlin.math.atan2(dx.toDouble(), dz.toDouble()))).toInt() % 360) + 360) % 360
        "  |  PIN ${pinDeg}° (${distM}m)"
    } else ""

    Surface(
        color = Color(0x880A0F14),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
    ) {
        Text(
            text = "◄ ${hud.gridSquare} · $cardinal %03d°$pinInfo ►".format(deg),
            style = MaterialTheme.typography.labelMedium,
            color = if (pinInfo.isNotEmpty()) LegendaryAmber else Color(0xFFF1F5F9),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MiniMapWidget(hud: MatchHudState, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // PUBG / GTA Style Square GPS Road Radar
        Surface(
            color = Color(0xFF1C261F).copy(alpha = 0.88f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(2.dp, SlateBorder),
            modifier = Modifier.size(106.dp).clickable(onClick = onClick).testTag("hud_minimap_button")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val scale = size.width / 460f // 460m tactical city radar span
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)

                // Building block footprints (GTA city radar blocks!)
                hud.buildingFootprints.forEach { b ->
                    val bx0 = cx + (b.minX - hud.playerX) * scale
                    val bz0 = cy + (b.minZ - hud.playerZ) * scale
                    val bw = (b.maxX - b.minX) * scale
                    val bh = (b.maxZ - b.minZ) * scale
                    if (bx0 + bw >= -10f && bx0 <= size.width + 10f && bz0 + bh >= -10f && bz0 <= size.height + 10f) {
                        drawRect(
                            color = if (b.isDowntown) Color(0xFF4A515A) else Color(0xFF5A5248),
                            topLeft = Offset(bx0, bz0),
                            size = androidx.compose.ui.geometry.Size(bw.coerceAtLeast(2f), bh.coerceAtLeast(2f))
                        )
                    }
                }

                // Paved roads & highways overlay (GTA GPS street style)
                hud.roadSegments.forEach { seg ->
                    val x1 = cx + (seg.x1 - hud.playerX) * scale
                    val y1 = cy + (seg.z1 - hud.playerZ) * scale
                    val x2 = cx + (seg.x2 - hud.playerX) * scale
                    val y2 = cy + (seg.z2 - hud.playerZ) * scale
                    drawLine(
                        color = if (seg.isDirt) Color(0xFF7B674A) else Color(0xFF9EA6B0),
                        start = Offset(x1, y1),
                        end = Offset(x2, y2),
                        strokeWidth = (seg.width * scale).coerceIn(2.2f, 6.5f)
                    )
                }

                // Safe-zone dashed guidance line (PUBG white guide line)
                val nx = cx + (hud.nextStormCenterX - hud.playerX) * scale
                val ny = cy + (hud.nextStormCenterZ - hud.playerZ) * scale
                drawLine(Color.White.copy(alpha = 0.65f), Offset(cx, cy), Offset(nx, ny), 1.5f, pathEffect = dash)

                // Current storm ring & next white safe-zone ring
                val sx = cx + (hud.stormCenterX - hud.playerX) * scale
                val sy = cy + (hud.stormCenterZ - hud.playerZ) * scale
                drawCircle(Color(0xFF3B82F6), radius = hud.stormRadius * scale, center = Offset(sx, sy), style = Stroke(2.5f))
                drawCircle(Color.White.copy(alpha = 0.85f), radius = hud.nextStormRadius * scale, center = Offset(nx, ny), style = Stroke(1.6f))

                // Waypoint Pin + GPS route line (clamped to radar edge if distant)
                if (hud.waypointX != null && hud.waypointZ != null) {
                    val wx = cx + (hud.waypointX - hud.playerX) * scale
                    val wy = cy + (hud.waypointZ - hud.playerZ) * scale
                    val clampedX = wx.coerceIn(7f, size.width - 7f)
                    val clampedY = wy.coerceIn(7f, size.height - 7f)
                    drawLine(LegendaryAmber.copy(alpha = 0.85f), Offset(cx, cy), Offset(clampedX, clampedY), 2f, pathEffect = dash)
                    drawCircle(LegendaryAmber, radius = 5f, center = Offset(clampedX, clampedY))
                }

                // Dynamic Blips (Airdrops, Speedboats, Tactical Buggies, SUVs, Gunshots)
                hud.minimapDots.forEach { dot ->
                    val dx = cx + (dot.x - hud.playerX) * scale
                    val dy = cy + (dot.z - hud.playerZ) * scale
                    if (dx in 0f..size.width && dy in 0f..size.height) {
                        when {
                            dot.isAirdrop -> drawCircle(LegendaryAmber, radius = 4.5f, center = Offset(dx, dy))
                            dot.isEnemyShot -> drawCircle(CrimsonDanger, radius = 3.2f, center = Offset(dx, dy))
                            dot.isBoat -> {
                                drawCircle(Color(0xFF0A1926), radius = 4.2f, center = Offset(dx, dy))
                                drawCircle(NeonCyan, radius = 3.2f, center = Offset(dx, dy))
                            }
                            dot.isBuggy -> {
                                drawCircle(Color(0xFF1F1608), radius = 3.8f, center = Offset(dx, dy))
                                drawCircle(Color(0xFFFBBF24), radius = 2.8f, center = Offset(dx, dy))
                            }
                            else -> drawCircle(Color(0xFFD1D5DB), radius = 2.6f, center = Offset(dx, dy))
                        }
                    }
                }

                // Player Tactical Direction Arrow at Center
                val fx = sin(hud.playerYawRad)
                val fz = cos(hud.playerYawRad)
                val path = Path().apply {
                    moveTo(cx + fx * 8f, cy + fz * 8f)
                    lineTo(cx - fx * 5f - fz * 5f, cy - fz * 5f + fx * 5f)
                    lineTo(cx - fx * 5f + fz * 5f, cy - fz * 5f - fx * 5f)
                    close()
                }
                drawPath(path, LegendaryAmber)
            }
        }
        Text("${hud.gridSquare} · MAP", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
private fun FullTacticalMapModal(
    hud: MatchHudState,
    onSetWaypoint: (Float, Float) -> Unit,
    onClearWaypoint: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(VoidObsidian.copy(alpha = 0.90f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xFF141B22),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(2.dp, SlateBorder),
            modifier = Modifier.width(520.dp).height(352.dp).clickable(enabled = false) {}
        ) {
            Row(modifier = Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Square PUBG A1-H8 Topographic Grid Map Canvas
                Box(
                    modifier = Modifier
                        .size(326.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF132A3E))
                        .border(1.5.dp, SlateBorder, RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val wx = ((offset.x / size.width) * WorldConfig.WORLD_SIZE) - WorldConfig.HALF_WORLD
                                val wz = ((offset.y / size.height) * WorldConfig.WORLD_SIZE) - WorldConfig.HALF_WORLD
                                onSetWaypoint(wx, wz)
                            }
                        }
                        .testTag("pubg_grid_map_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val toX = { wx: Float -> ((wx + WorldConfig.HALF_WORLD) / WorldConfig.WORLD_SIZE) * size.width }
                        val toY = { wz: Float -> ((wz + WorldConfig.HALF_WORLD) / WorldConfig.WORLD_SIZE) * size.height }
                        val rScale = size.width / WorldConfig.WORLD_SIZE
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

                        // Island Topographic Base (PUBG Erangel earthy land mass + biome tints)
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        drawCircle(Color(0xFF4C5E3D), radius = size.minDimension * 0.43f, center = Offset(cx, cy))
                        // Subtle biome quadrant washes (Snow NE, Desert SE, Swamp SW)
                        drawRect(Color(0xFF8C979E).copy(alpha = 0.36f), Offset(cx, size.height * 0.10f), androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.40f))
                        drawRect(Color(0xFF8C724A).copy(alpha = 0.38f), Offset(cx, cy), androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.40f))
                        drawRect(Color(0xFF34412D).copy(alpha = 0.35f), Offset(size.width * 0.10f, cy), androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.40f))
                        // Downtown Concrete City Core
                        drawRect(Color(0xFF42474E), Offset(toX(-210f), toY(-210f)), androidx.compose.ui.geometry.Size(420f * rScale, 420f * rScale))

                        // Building Footprints
                        hud.buildingFootprints.forEach { b ->
                            drawRect(
                                Color(0xFF7B828C),
                                Offset(toX(b.minX), toY(b.minZ)),
                                androidx.compose.ui.geometry.Size(((b.maxX - b.minX) * rScale).coerceAtLeast(1.8f), ((b.maxZ - b.minZ) * rScale).coerceAtLeast(1.8f))
                            )
                        }

                        // Full GTA Highway & Downtown Street Network
                        hud.roadSegments.forEach { seg ->
                            drawLine(
                                color = if (seg.isDirt) Color(0xFF9E8762) else Color(0xFFD6DAE0),
                                start = Offset(toX(seg.x1), toY(seg.z1)),
                                end = Offset(toX(seg.x2), toY(seg.z2)),
                                strokeWidth = if (seg.isHighway) 2.8f else 1.8f
                            )
                        }

                        // PUBG A1-H8 8x8 Tactical Grid Lines & Coordinate Labels
                        val cell = size.width / 8f
                        val labelPaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.argb(215, 226, 232, 240)
                            textSize = 18f
                            isAntiAlias = true
                            typeface = android.graphics.Typeface.MONOSPACE
                        }
                        val poiPaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.argb(240, 255, 245, 215)
                            textSize = 16f
                            isAntiAlias = true
                            isFakeBoldText = true
                            textAlign = android.graphics.Paint.Align.CENTER
                            setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
                        }
                        for (g in 1 until 8) {
                            drawLine(Color.White.copy(alpha = 0.22f), Offset(g * cell, 0f), Offset(g * cell, size.height), 1f)
                            drawLine(Color.White.copy(alpha = 0.22f), Offset(0f, g * cell), Offset(size.width, g * cell), 1f)
                        }
                        for (g in 0 until 8) {
                            val colLetter = ('A'.code + g).toChar().toString()
                            drawContext.canvas.nativeCanvas.drawText(colLetter, g * cell + 5f, 17f, labelPaint)
                            drawContext.canvas.nativeCanvas.drawText("${g + 1}", 4f, g * cell + 34f, labelPaint)
                        }

                        // Transport Plane Flight Path
                        drawLine(
                            Color.White.copy(alpha = 0.72f),
                            Offset(toX(hud.planeStartX), toY(hud.planeStartZ)),
                            Offset(toX(hud.planeEndX), toY(hud.planeEndZ)),
                            2.2f,
                            pathEffect = dash
                        )

                        // Blue Storm Zone & White Next Safe Circle
                        drawCircle(Color(0xFF3B82F6), radius = hud.stormRadius * rScale, center = Offset(toX(hud.stormCenterX), toY(hud.stormCenterZ)), style = Stroke(3.2f))
                        drawCircle(Color.White, radius = hud.nextStormRadius * rScale, center = Offset(toX(hud.nextStormCenterX), toY(hud.nextStormCenterZ)), style = Stroke(2.2f))

                        // Named Towns / POIs
                        hud.minimapPois.forEach { p ->
                            val px = toX(p.x)
                            val py = toY(p.z)
                            drawContext.canvas.nativeCanvas.drawText(p.name.uppercase(), px, py - 4f, poiPaint)
                        }

                        // Vehicles across Island (Speedboats in Cyan, Tactical Buggies in Gold, SUVs in Silver)
                        hud.minimapDots.filter { it.isVehicle }.forEach { v ->
                            val vx = toX(v.x)
                            val vy = toY(v.z)
                            when {
                                v.isBoat -> {
                                    drawCircle(VoidObsidian, radius = 4.4f, center = Offset(vx, vy))
                                    drawCircle(NeonCyan, radius = 3.3f, center = Offset(vx, vy))
                                }
                                v.isBuggy -> {
                                    drawCircle(VoidObsidian, radius = 4.0f, center = Offset(vx, vy))
                                    drawCircle(Color(0xFFFBBF24), radius = 3.0f, center = Offset(vx, vy))
                                }
                                else -> {
                                    drawCircle(VoidObsidian, radius = 3.6f, center = Offset(vx, vy))
                                    drawCircle(Color(0xFFE2E8F0), radius = 2.6f, center = Offset(vx, vy))
                                }
                            }
                        }

                        // Airdrops
                        hud.minimapDots.filter { it.isAirdrop }.forEach { d ->
                            drawCircle(CrimsonDanger, radius = 5.5f, center = Offset(toX(d.x), toY(d.z)))
                        }

                        // Player & Waypoint Pin + GPS Dashed Line
                        val plX = toX(hud.playerX)
                        val plY = toY(hud.playerZ)
                        if (hud.waypointX != null && hud.waypointZ != null) {
                            val wpX = toX(hud.waypointX)
                            val wpY = toY(hud.waypointZ)
                            drawLine(LegendaryAmber, Offset(plX, plY), Offset(wpX, wpY), 2.4f, pathEffect = dash)
                            drawCircle(LegendaryAmber, radius = 7f, center = Offset(wpX, wpY))
                            drawCircle(VoidObsidian, radius = 3f, center = Offset(wpX, wpY))
                        }
                        drawCircle(NeonCyan, radius = 6f, center = Offset(plX, plY))
                        drawCircle(Color.White, radius = 6f, center = Offset(plX, plY), style = Stroke(1.8f))
                    }
                }

                // Right Tactical Legend & Waypoint Controls
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("TACTICAL MAP", style = MaterialTheme.typography.headlineMedium, color = LegendaryAmber)
                        Text("GRID: ${hud.gridSquare}", style = MaterialTheme.typography.labelLarge, color = NeonCyan)
                        Text("Tap anywhere on the A1–H8 grid to place a GPS Waypoint Pin.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Spacer(Modifier.height(2.dp))
                        Text("• White Ring: Next Safe Zone", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        Text("• Blue Ring: Storm Wall", style = MaterialTheme.typography.labelSmall, color = Color(0xFF60A5FA))
                        Text("• Cyan Dot: Assault Speedboat", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                        Text("• Gold Dot: Tactical Buggy / SUV", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
                        Text("• Red Dot: Supply Airdrop", style = MaterialTheme.typography.labelSmall, color = CrimsonDanger)
                        if (hud.waypointX != null && hud.waypointZ != null) {
                            val dist = sqrt((hud.waypointX - hud.playerX) * (hud.waypointX - hud.playerX) + (hud.waypointZ - hud.playerZ) * (hud.waypointZ - hud.playerZ)).toInt()
                            Text("PIN DISTANCE: ${dist}m", style = MaterialTheme.typography.labelLarge, color = LegendaryAmber)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hud.waypointX != null) {
                            Button(
                                onClick = onClearWaypoint,
                                colors = ButtonDefaults.buttonColors(containerColor = SlateBorder, contentColor = LegendaryAmber),
                                modifier = Modifier.fillMaxWidth().height(40.dp)
                            ) { Text("CLEAR PIN", style = MaterialTheme.typography.labelLarge) }
                        }
                        Button(
                            onClick = onClose,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = VoidObsidian),
                            modifier = Modifier.fillMaxWidth().height(42.dp)
                        ) { Text("CLOSE MAP", style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudChip(text: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0x8A0A0F14),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
