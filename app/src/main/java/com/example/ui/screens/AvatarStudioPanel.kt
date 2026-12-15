package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.config.AvatarBodyType
import com.example.game.config.AvatarFacewear
import com.example.game.config.AvatarHairColor
import com.example.game.config.AvatarHairStyle
import com.example.game.config.AvatarOutfitStyle
import com.example.game.config.AvatarPresets
import com.example.game.config.AvatarProfile
import com.example.game.config.AvatarSkinTone
import com.example.game.progression.CosmeticCategory
import com.example.game.progression.ProgressionCatalog
import com.example.game.render.LobbyWeaponPose
import com.example.game.save.PlayerSaveData
import com.example.ui.theme.LegendaryAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.SlateArmor
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidObsidian

enum class AvatarStudioTab(val label: String, val focusMode: Int) {
    HEROES("HEROES", 0),
    FACE("FACE", 2),
    HAIR("HAIR", 2),
    STYLE("STYLE", 0)
}

@Composable
fun AvatarStudioPanel(
    save: PlayerSaveData,
    selectedTab: AvatarStudioTab,
    previewGearLevel: Int,
    weaponPose: LobbyWeaponPose,
    onSelectTab: (AvatarStudioTab) -> Unit,
    onUpdateAvatar: ((AvatarProfile) -> AvatarProfile) -> Unit,
    onEquipCosmetic: (String) -> Unit,
    onSelectGearLevel: (Int) -> Unit,
    onSelectPose: (LobbyWeaponPose) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val avatar = save.avatar
    val scrollState = rememberScrollState()

    Surface(
        color = VoidObsidian.copy(alpha = 0.88f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, NeonCyan.copy(alpha = 0.65f)),
        modifier = modifier
            .width(336.dp)
            .fillMaxHeight()
            .testTag("avatar_studio_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.Face, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                    Column {
                        Text("AVATAR STUDIO", style = MaterialTheme.typography.titleMedium, color = NeonCyan, fontWeight = FontWeight.Bold)
                        Text("LIVE 360° HERO CUSTOMIZER", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                    }
                }
                Surface(
                    color = SlateArmor,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("avatar_studio_close")
                        .clickable(onClick = onClose)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = "Close Avatar Studio", tint = TextPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // 4 Studio Category Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SlateArmor.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                AvatarStudioTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    Surface(
                        color = if (active) NeonCyan.copy(alpha = 0.25f) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                        border = if (active) BorderStroke(1.dp, NeonCyan) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .testTag("avatar_tab_${tab.name.lowercase()}")
                            .clickable { onSelectTab(tab) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) NeonCyan else TextSecondary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Scrollable Tab Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    AvatarStudioTab.HEROES -> {
                        StudioSectionLabel("ICONIC HERO PRESETS")
                        AvatarPresets.HEROES.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { hero ->
                                    val selected = avatar.presetId == hero.id
                                    val badge = Color(hero.badgeColor)
                                    Surface(
                                        color = if (selected) badge.copy(alpha = 0.22f) else SlateArmor.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) badge else SlateBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(64.dp)
                                            .testTag("hero_preset_${hero.id}")
                                            .clickable {
                                                onSelectGearLevel(0) // Show face, hair & outfit cleanly!
                                                onUpdateAvatar { hero.profile }
                                                onEquipCosmetic("skin_cyber_scout")
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = hero.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = if (selected) badge else TextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(badge)
                                                )
                                            }
                                            Text(
                                                text = hero.role,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AvatarStudioTab.FACE -> {
                        StudioSectionLabel("BODY SILHOUETTE")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AvatarBodyType.entries.forEach { body ->
                                val active = avatar.bodyEnum() == body
                                StudioChip(
                                    label = body.label,
                                    selected = active,
                                    accent = NeonCyan,
                                    tag = "avatar_body_${body.name.lowercase()}",
                                    modifier = Modifier.weight(1f)
                                ) {
                                    onUpdateAvatar { it.copy(bodyType = body.name, presetId = "custom") }
                                }
                            }
                        }

                        StudioSectionLabel("SKIN TONE")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AvatarSkinTone.entries.forEach { tone ->
                                val active = avatar.skinToneEnum() == tone
                                SwatchButton(
                                    color = Color(tone.argb),
                                    label = tone.label,
                                    selected = active,
                                    tag = "avatar_skin_${tone.name.lowercase()}"
                                ) {
                                    onUpdateAvatar { it.copy(skinTone = tone.name) }
                                }
                            }
                        }

                        StudioSectionLabel("FACEWEAR & MASKS")
                        AvatarFacewear.entries.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                pair.forEach { fw ->
                                    val active = avatar.facewearEnum() == fw
                                    StudioChip(
                                        label = fw.label,
                                        selected = active,
                                        accent = LegendaryAmber,
                                        tag = "avatar_facewear_${fw.name.lowercase()}",
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        onSelectGearLevel(0)
                                        onUpdateAvatar { it.copy(facewear = fw.name) }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    AvatarStudioTab.HAIR -> {
                        StudioSectionLabel("3D HAIRSTYLE")
                        AvatarHairStyle.entries.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                pair.forEach { style ->
                                    val active = avatar.hairStyleEnum() == style
                                    StudioChip(
                                        label = style.label,
                                        selected = active,
                                        accent = NeonCyan,
                                        tag = "avatar_hair_${style.name.lowercase()}",
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        onSelectGearLevel(0)
                                        onUpdateAvatar { it.copy(hairStyle = style.name) }
                                    }
                                }
                            }
                        }

                        StudioSectionLabel("HAIR COLOR")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AvatarHairColor.entries.forEach { hc ->
                                val active = avatar.hairColorEnum() == hc
                                SwatchButton(
                                    color = Color(hc.argb),
                                    label = hc.label.substringBefore(" "),
                                    selected = active,
                                    tag = "avatar_haircol_${hc.name.lowercase()}"
                                ) {
                                    onSelectGearLevel(0)
                                    onUpdateAvatar { it.copy(hairColor = hc.name) }
                                }
                            }
                        }
                    }

                    AvatarStudioTab.STYLE -> {
                        StudioSectionLabel("OUTFIT CUT")
                        AvatarOutfitStyle.entries.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                pair.forEach { st ->
                                    val active = avatar.outfitStyleEnum() == st
                                    StudioChip(
                                        label = st.label,
                                        selected = active,
                                        accent = NeonCyan,
                                        tag = "avatar_outfit_${st.name.lowercase()}",
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        onUpdateAvatar { it.copy(outfitStyle = st.name) }
                                    }
                                }
                            }
                        }

                        StudioSectionLabel("HERO STANCE")
                        LobbyWeaponPose.entries.chunked(3).forEach { chunk ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                chunk.forEach { pose ->
                                    StudioChip(
                                        label = pose.label,
                                        selected = weaponPose == pose,
                                        accent = LegendaryAmber,
                                        tag = "studio_pose_${pose.name.lowercase()}",
                                        modifier = Modifier.weight(1f)
                                    ) { onSelectPose(pose) }
                                }
                                repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }

                        StudioSectionLabel("ARMOR PREVIEW")
                        val gearLabels = listOf("STYLE", "LV.1", "LV.2", "LV.3")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            gearLabels.forEachIndexed { lvl, lbl ->
                                StudioChip(
                                    label = lbl,
                                    selected = previewGearLevel == lvl,
                                    accent = LegendaryAmber,
                                    tag = "studio_gear_$lvl",
                                    modifier = Modifier.weight(1f)
                                ) { onSelectGearLevel(lvl) }
                            }
                        }

                        val ownedSkins = ProgressionCatalog.COSMETICS.filter {
                            it.category == CosmeticCategory.CHARACTER_SKIN && it.id in save.ownedCosmetics
                        }
                        if (ownedSkins.isNotEmpty()) {
                            StudioSectionLabel("OWNED COLORWAYS")
                            ownedSkins.chunked(2).forEach { pair ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    pair.forEach { skin ->
                                        val selected = skin.id == save.equippedCharacterSkin
                                        StudioChip(
                                            label = skin.name,
                                            selected = selected,
                                            accent = NeonCyan,
                                            tag = "studio_skin_${skin.id}",
                                            modifier = Modifier.weight(1f)
                                        ) { onEquipCosmetic(skin.id) }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp
    )
}

@Composable
private fun StudioChip(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.24f) else SlateArmor.copy(alpha = 0.78f),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else SlateBorder),
        modifier = modifier
            .height(38.dp)
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) accent else TextPrimary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SwatchButton(
    color: Color,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(color)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) NeonCyan else SlateBorder, CircleShape)
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = label,
                    tint = if (color.red + color.green + color.blue > 1.7f) VoidObsidian else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) NeonCyan else TextSecondary,
            fontSize = 8.sp
        )
    }
}
