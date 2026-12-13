package com.example.game.config

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.RarityCommon
import com.example.ui.theme.RarityEpic
import com.example.ui.theme.RarityLegendary
import com.example.ui.theme.RarityRare
import com.example.ui.theme.RarityUncommon

// ============================================================================
// SECTION: CONFIG — World, Weapons, Rarities, Storm, Biomes, Ranks & Bots
// ============================================================================

object WorldConfig {
    const val WORLD_SIZE = 2000f
    const val HALF_WORLD = WORLD_SIZE / 2f
    const val WATER_LEVEL = 0f
    const val SWIM_DEPTH = -0.8f
    const val TOTAL_PLAYERS = 30
    const val BOT_COUNT = 29
    const val MAX_DELTA_TIME = 0.05f
    const val GRAVITY = 28f
    const val PLANE_ALTITUDE = 260f
    const val PARACHUTE_OPEN_ALTITUDE = 68f
    const val BASE_MOVE_SPEED = 8.4f
    const val SPRINT_MULTIPLIER = 1.48f
    const val CROUCH_MULTIPLIER = 0.56f
    const val SLIDE_SPEED = 14.5f
    const val SWIM_MULTIPLIER = 0.55f
    const val JUMP_VELOCITY = 10.6f
    const val PLAYER_HEIGHT = 1.85f
    const val PLAYER_CROUCH_HEIGHT = 1.15f
    const val PLAYER_RADIUS = 0.48f
    const val MAX_HP = 100f
    const val MAX_SHIELD = 100f
    const val MAX_STAMINA = 100f
}

enum class GraphicsQuality(
    val label: String,
    val drawDistance: Float,
    val treeDensity: Float,
    val particleMultiplier: Float,
    val terrainStep: Int,
    val shadowsEnabled: Boolean
) {
    LOW("Low", 260f, 0.45f, 0.5f, 2, false),
    MEDIUM("Medium", 420f, 0.75f, 0.8f, 1, true),
    HIGH("High", 620f, 1.0f, 1.0f, 1, true)
}

enum class Biome(val label: String, val footstepPitch: Float, val speedMod: Float) {
    FOREST("Forest", 1.0f, 1.0f),
    DESERT("Desert", 0.85f, 0.98f),
    SNOW("Snow", 1.18f, 0.94f),
    SWAMP("Swamp", 0.72f, 0.78f),
    WATER("Water", 0.65f, 0.58f)
}

enum class TimeOfDay(
    val label: String,
    val skyTop: FloatArray,
    val skyHorizon: FloatArray,
    val sunColor: FloatArray,
    val ambientStrength: Float,
    val fogColor: FloatArray,
    val isNight: Boolean
) {
    DAY(
        "Clear Daylight",
        floatArrayOf(0.16f, 0.42f, 0.78f),
        floatArrayOf(0.68f, 0.79f, 0.89f),
        floatArrayOf(1.12f, 1.04f, 0.92f),
        0.52f,
        floatArrayOf(0.64f, 0.74f, 0.84f),
        false
    ),
    SUNSET(
        "Golden Hour",
        floatArrayOf(0.18f, 0.28f, 0.52f),
        floatArrayOf(0.96f, 0.58f, 0.34f),
        floatArrayOf(1.22f, 0.78f, 0.44f),
        0.44f,
        floatArrayOf(0.76f, 0.54f, 0.39f),
        false
    ),
    NIGHT(
        "Tactical Dusk",
        floatArrayOf(0.03f, 0.06f, 0.14f),
        floatArrayOf(0.12f, 0.17f, 0.28f),
        floatArrayOf(0.58f, 0.68f, 0.88f),
        0.30f,
        floatArrayOf(0.09f, 0.13f, 0.22f),
        true
    )
}

enum class WeatherCondition(
    val label: String,
    val targetFog: Float,
    val targetRain: Float,
    val targetWind: Float,
    val targetOvercast: Float
) {
    CLEAR("CLEAR", 0.04f, 0.0f, 0.16f, 0.06f),
    WINDY("GUSTY WIND", 0.18f, 0.0f, 0.78f, 0.34f),
    DENSE_FOG("DENSE FOG", 0.88f, 0.08f, 0.28f, 0.72f),
    RAIN_STORM("RAIN STORM", 0.54f, 0.96f, 0.92f, 0.94f)
}

enum class Rarity(
    val label: String,
    val color: Color,
    val rgb: FloatArray,
    val statMultiplier: Float,
    val dropWeight: Int
) {
    COMMON("Common", RarityCommon, floatArrayOf(0.62f, 0.64f, 0.69f), 1.00f, 44),
    UNCOMMON("Uncommon", RarityUncommon, floatArrayOf(0.13f, 0.77f, 0.37f), 1.10f, 28),
    RARE("Rare", RarityRare, floatArrayOf(0.23f, 0.51f, 0.96f), 1.22f, 16),
    EPIC("Epic", RarityEpic, floatArrayOf(0.66f, 0.33f, 0.97f), 1.35f, 9),
    LEGENDARY("Legendary", RarityLegendary, floatArrayOf(0.96f, 0.62f, 0.04f), 1.50f, 3)
}

enum class AmmoType(val label: String, val shortName: String, val pickupAmount: Int) {
    LIGHT("Light Ammo", "9MM", 32),
    MEDIUM("Medium Ammo", "5.56", 28),
    HEAVY("Heavy Ammo", ".50", 12),
    SHELLS("Shotgun Shells", "12G", 10),
    ROCKETS("Rockets", "RPG", 3)
}

enum class AttachmentType(val label: String, val shortCode: String) {
    SCOPE("2x/4x/8x Tactical Optic", "OPT"),
    RED_DOT("1x Holo Sight", "HLO"),
    SILENCER("Tactical Silencer", "SIL"),
    EXTENDED_MAG("Extended Mag", "EXT"),
    GRIP("Vertical Grip", "GRP")
}

enum class WeaponClass(
    val id: String,
    val displayName: String,
    val ammoType: AmmoType,
    val baseDamage: Float,
    val fireRate: Float,        // rounds per second
    val spreadDeg: Float,
    val recoilKick: Float,
    val magSize: Int,
    val reloadTime: Float,
    val isHitscan: Boolean,
    val projectileSpeed: Float, // physical ballistic muzzle velocity (m/s)
    val range: Float,
    val headshotMult: Float,
    val pellets: Int = 1,
    val splashRadius: Float = 0f,
    val hasDefaultScope: Boolean = false,
    val hasDefaultRedDot: Boolean = false,
    val soundRadius: Float = 180f,
    val autoFire: Boolean = true,
    val bulletGravity: Float = 9.81f,
    val airDrag: Float = 0.06f,
    val horizontalRecoil: Float = 0.35f,
    val recoilRecovery: Float = 10.5f,
    val maxScopeZoom: Int = 8
) {
    PISTOL(
        "pistol", "Pulse Pistol", AmmoType.LIGHT, 21f, 4.8f, 1.6f, 0.85f, 15, 1.25f,
        false, 255f, 120f, 1.85f, autoFire = false,
        bulletGravity = 11.2f, airDrag = 0.14f, horizontalRecoil = 0.24f, recoilRecovery = 14.0f, maxScopeZoom = 2
    ),
    REVOLVER(
        "revolver", "Magnum .44", AmmoType.HEAVY, 44f, 1.6f, 1.0f, 2.3f, 6, 1.75f,
        false, 320f, 165f, 2.1f, autoFire = false,
        bulletGravity = 10.6f, airDrag = 0.10f, horizontalRecoil = 0.42f, recoilRecovery = 9.5f, maxScopeZoom = 4
    ),
    SMG(
        "smg", "Vector SMG", AmmoType.LIGHT, 15f, 11.5f, 2.5f, 0.72f, 30, 1.6f,
        false, 285f, 115f, 1.65f, hasDefaultRedDot = true,
        bulletGravity = 11.5f, airDrag = 0.15f, horizontalRecoil = 0.56f, recoilRecovery = 13.5f, maxScopeZoom = 4
    ),
    ASSAULT_RIFLE(
        "ar", "Valkyrie AR", AmmoType.MEDIUM, 24f, 6.8f, 1.35f, 1.15f, 30, 2.0f,
        false, 470f, 260f, 1.85f, hasDefaultScope = true, hasDefaultRedDot = true,
        bulletGravity = 10.8f, airDrag = 0.065f, horizontalRecoil = 0.48f, recoilRecovery = 11.0f, maxScopeZoom = 8
    ),
    LMG(
        "lmg", "Titan LMG", AmmoType.MEDIUM, 22f, 8.2f, 2.7f, 1.45f, 65, 3.2f,
        false, 445f, 230f, 1.7f, hasDefaultScope = true,
        bulletGravity = 11.0f, airDrag = 0.075f, horizontalRecoil = 0.72f, recoilRecovery = 8.8f, maxScopeZoom = 8
    ),
    SHOTGUN(
        "shotgun", "Striker Pump", AmmoType.SHELLS, 14f, 1.15f, 6.2f, 3.1f, 6, 2.2f,
        false, 310f, 52f, 1.5f, pellets = 8, autoFire = false,
        bulletGravity = 13.5f, airDrag = 0.34f, horizontalRecoil = 0.65f, recoilRecovery = 8.5f, maxScopeZoom = 2
    ),
    SNIPER(
        "sniper", "Phantom Sniper", AmmoType.HEAVY, 86f, 0.68f, 0.12f, 3.6f, 5, 2.5f,
        false, 680f, 480f, 2.35f, hasDefaultScope = true, soundRadius = 280f, autoFire = false,
        bulletGravity = 9.81f, airDrag = 0.032f, horizontalRecoil = 0.32f, recoilRecovery = 7.2f, maxScopeZoom = 8
    ),
    MARKSMAN(
        "marksman", "DMR Specter", AmmoType.MEDIUM, 46f, 2.8f, 0.55f, 1.85f, 16, 2.05f,
        false, 560f, 360f, 2.05f, hasDefaultScope = true, autoFire = false,
        bulletGravity = 10.2f, airDrag = 0.045f, horizontalRecoil = 0.38f, recoilRecovery = 9.8f, maxScopeZoom = 8
    ),
    CROSSBOW(
        "crossbow", "Shadow Crossbow", AmmoType.HEAVY, 78f, 0.9f, 0.35f, 1.1f, 1, 1.35f,
        false, 118f, 220f, 2.2f, hasDefaultScope = true, soundRadius = 24f, autoFire = false,
        bulletGravity = 14.5f, airDrag = 0.09f, horizontalRecoil = 0.16f, recoilRecovery = 12.0f, maxScopeZoom = 8
    ),
    ROCKET_LAUNCHER(
        "rpg", "Nova Launcher", AmmoType.ROCKETS, 115f, 0.48f, 1.1f, 4.4f, 1, 2.9f,
        false, 66f, 260f, 1.0f, splashRadius = 11f, soundRadius = 320f, autoFire = false,
        bulletGravity = 3.2f, airDrag = 0.01f, horizontalRecoil = 0.55f, recoilRecovery = 6.5f, maxScopeZoom = 4
    )
}

enum class ConsumableType(
    val label: String,
    val channelSeconds: Float,
    val hpGain: Float,
    val shieldGain: Float,
    val speedBoostSeconds: Float = 0f,
    val maxCap: Float = 100f
) {
    BANDAGE("Bandage", 1.5f, 30f, 0f, maxCap = 85f),
    MEDKIT("Medkit", 3.0f, 100f, 0f, maxCap = 100f),
    SMALL_SHIELD("Mini Shield", 1.3f, 0f, 30f, maxCap = 60f),
    BIG_SHIELD("Shield Pot", 2.5f, 0f, 50f, maxCap = 100f),
    ENERGY_DRINK("Volt Drink", 1.5f, 20f, 20f, speedBoostSeconds = 12f, maxCap = 100f)
}

enum class GrenadeType(val label: String, val fuseTime: Float, val radius: Float) {
    FRAG("Frag Grenade", 2.3f, 10f),
    SMOKE("Smoke Grenade", 1.5f, 12f),
    FLASH("Flashbang", 1.4f, 14f)
}

data class StormStage(
    val stageNumber: Int,
    val waitSeconds: Float,
    val shrinkSeconds: Float,
    val targetRadius: Float,
    val damagePerSecond: Float
)

object StormConfig {
    // 7 stages tuned for exciting, approachable matches with fair rotation time
    val STAGES = listOf(
        StormStage(1, 32f, 42f, 660f, 0.8f),
        StormStage(2, 26f, 36f, 440f, 1.5f),
        StormStage(3, 22f, 32f, 270f, 3f),
        StormStage(4, 18f, 28f, 150f, 5f),
        StormStage(5, 15f, 24f, 75f, 7f),
        StormStage(6, 12f, 22f, 30f, 10f),
        StormStage(7, 10f, 20f, 0f, 13f)
    )
}

enum class BotPersonality(
    val label: String,
    val aggression: Float,
    val lootBias: Float,
    val bushBias: Float,
    val airdropBias: Float
) {
    AGGRESSIVE("Aggressive", 0.92f, 0.45f, 0.08f, 0.85f),
    SNEAKY("Sneaky", 0.42f, 0.60f, 0.82f, 0.35f),
    CAMPER("Camper", 0.35f, 0.55f, 0.90f, 0.25f),
    LOOTER("Looter", 0.48f, 0.95f, 0.30f, 0.92f),
    HUNTER("Hunter", 0.85f, 0.55f, 0.25f, 0.78f)
}

enum class RankTier(
    val title: String,
    val minRp: Int,
    val color: Color,
    val botAccuracyScale: Float,
    val botReactionDelay: Float
) {
    BRONZE("Bronze", 0, Color(0xFFCD7F32), 0.24f, 1.15f),
    SILVER("Silver", 600, Color(0xFFC0C9D6), 0.34f, 0.95f),
    GOLD("Gold", 1400, Color(0xFFFFC107), 0.45f, 0.78f),
    PLATINUM("Platinum", 2400, Color(0xFF38BDF8), 0.56f, 0.62f),
    DIAMOND("Diamond", 3600, Color(0xFFA855F7), 0.66f, 0.48f),
    CHAMPION("Champion", 5000, Color(0xFFFF2A85), 0.76f, 0.36f);

    companion object {
        fun fromRp(rp: Int): Pair<RankTier, Int> {
            val tier = entries.lastOrNull { rp >= it.minRp } ?: BRONZE
            val nextMin = entries.getOrNull(tier.ordinal + 1)?.minRp ?: (tier.minRp + 1500)
            val span = (nextMin - tier.minRp).coerceAtLeast(1)
            val progress = ((rp - tier.minRp).coerceAtLeast(0).toFloat() / span.toFloat()).coerceIn(0f, 0.999f)
            // Division III -> II -> I
            val division = 3 - (progress * 3f).toInt().coerceIn(0, 2)
            return tier to division
        }

        fun divisionRoman(div: Int): String = when (div) {
            1 -> "I"
            2 -> "II"
            else -> "III"
        }
    }
}

object BotRoster {
    val NAMES = listOf(
        "KuroVex", "NovaStrike", "GhostHex", "Viper99", "ZeroPulse",
        "ApexByte", "FrostWraith", "RiftWalker", "ShadowLynx", "BlazeKite",
        "EchoSniper", "CobaltFox", "PyroMantis", "DriftKing", "VoltReaper",
        "CyberFang", "TitanWolf", "NeonSpectre", "AstraValk", "RoguePixel",
        "StormCrow", "KestrelX", "SableHawk", "DuneStalker", "MireGhost",
        "HelixOne", "OnyxBlade", "PulseRider", "ZenithBot", "VortexRay",
        "GlitchAce", "CrimsonJax", "OrionBolt", "SierraSix", "IronClaw"
    )
}
