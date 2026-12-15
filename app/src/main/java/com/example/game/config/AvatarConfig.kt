package com.example.game.config

import com.squareup.moshi.JsonClass
import kotlin.random.Random

// ============================================================================
// SECTION: PUBG / FREE FIRE HERO AVATAR CUSTOMIZATION DATA & ICONIC PRESETS
// ============================================================================

enum class AvatarBodyType(val label: String) {
    MALE("MALE"),
    FEMALE("FEMALE")
}

enum class AvatarSkinTone(val label: String, val rgb: FloatArray, val argb: Long) {
    FAIR("FAIR", floatArrayOf(0.95f, 0.80f, 0.72f), 0xFFF2CCB8L),
    WARM_TAN("TAN", floatArrayOf(0.88f, 0.69f, 0.56f), 0xFFE0B08FL),
    OLIVE("OLIVE", floatArrayOf(0.80f, 0.63f, 0.48f), 0xFFCCA17AL),
    BRONZE("BRONZE", floatArrayOf(0.64f, 0.45f, 0.33f), 0xFFA37354L),
    DEEP("DEEP", floatArrayOf(0.42f, 0.28f, 0.21f), 0xFF6B4736L)
}

enum class AvatarHairStyle(val label: String) {
    UNDERCUT("UNDERCUT"),
    SPIKY_RONIN("RONIN SPIKE"),
    HIGH_PONYTAIL("PONYTAIL"),
    STREET_BOB("VALKYRIE BOB"),
    BUZZ_FADE("BUZZ FADE"),
    TACTICAL_BEANIE("BEANIE")
}

enum class AvatarHairColor(val label: String, val rgb: FloatArray, val argb: Long) {
    JET_BLACK("JET BLACK", floatArrayOf(0.11f, 0.11f, 0.13f), 0xFF1C1C21L),
    ESPRESSO("ESPRESSO", floatArrayOf(0.26f, 0.17f, 0.12f), 0xFF422B1FL),
    PLATINUM("PLATINUM", floatArrayOf(0.86f, 0.89f, 0.94f), 0xFFDCE3F0L),
    CRIMSON("CRIMSON", floatArrayOf(0.76f, 0.14f, 0.18f), 0xFFC2242EL),
    ASH_BLONDE("ASH BLONDE", floatArrayOf(0.78f, 0.68f, 0.50f), 0xFFC7AD80L),
    CYBER_CYAN("CYBER CYAN", floatArrayOf(0.10f, 0.78f, 0.92f), 0xFF1AC7EBL)
}

enum class AvatarFacewear(val label: String) {
    NONE("OPEN FACE"),
    AVIATOR_SHADES("AVIATORS"),
    SKULL_MASK("GHOST MASK"),
    CYBER_VISOR("CYBER VISOR"),
    RESPIRATOR("REBREATHER")
}

enum class AvatarOutfitStyle(val label: String) {
    COMBAT_JACKET("SPEC-OPS"),
    STREET_BOMBER("BOMBER"),
    TECH_TRENCH("RONIN COAT"),
    SLEEVELESS_TAC("MERC TANK")
}

@JsonClass(generateAdapter = true)
data class AvatarProfile(
    val presetId: String = "victor",
    val bodyType: String = AvatarBodyType.MALE.name,
    val skinTone: String = AvatarSkinTone.WARM_TAN.name,
    val hairStyle: String = AvatarHairStyle.UNDERCUT.name,
    val hairColor: String = AvatarHairColor.JET_BLACK.name,
    val facewear: String = AvatarFacewear.AVIATOR_SHADES.name,
    val outfitStyle: String = AvatarOutfitStyle.COMBAT_JACKET.name
) {
    fun bodyEnum(): AvatarBodyType =
        runCatching { AvatarBodyType.valueOf(bodyType) }.getOrDefault(AvatarBodyType.MALE)

    fun skinToneEnum(): AvatarSkinTone =
        runCatching { AvatarSkinTone.valueOf(skinTone) }.getOrDefault(AvatarSkinTone.WARM_TAN)

    fun hairStyleEnum(): AvatarHairStyle =
        runCatching { AvatarHairStyle.valueOf(hairStyle) }.getOrDefault(AvatarHairStyle.UNDERCUT)

    fun hairColorEnum(): AvatarHairColor =
        runCatching { AvatarHairColor.valueOf(hairColor) }.getOrDefault(AvatarHairColor.JET_BLACK)

    fun facewearEnum(): AvatarFacewear =
        runCatching { AvatarFacewear.valueOf(facewear) }.getOrDefault(AvatarFacewear.AVIATOR_SHADES)

    fun outfitStyleEnum(): AvatarOutfitStyle =
        runCatching { AvatarOutfitStyle.valueOf(outfitStyle) }.getOrDefault(AvatarOutfitStyle.COMBAT_JACKET)
}

data class AvatarHeroPreset(
    val id: String,
    val name: String,
    val role: String,
    val badgeColor: Long,
    val profile: AvatarProfile,
    val defaultJacketRgb: FloatArray,
    val defaultAccentRgb: FloatArray
)

object AvatarPresets {
    val HEROES: List<AvatarHeroPreset> = listOf(
        AvatarHeroPreset(
            id = "victor",
            name = "VICTOR",
            role = "VETERAN ASSAULT",
            badgeColor = 0xFFFFB300L,
            profile = AvatarProfile(
                presetId = "victor",
                bodyType = AvatarBodyType.MALE.name,
                skinTone = AvatarSkinTone.WARM_TAN.name,
                hairStyle = AvatarHairStyle.UNDERCUT.name,
                hairColor = AvatarHairColor.ESPRESSO.name,
                facewear = AvatarFacewear.AVIATOR_SHADES.name,
                outfitStyle = AvatarOutfitStyle.COMBAT_JACKET.name
            ),
            defaultJacketRgb = floatArrayOf(0.24f, 0.28f, 0.25f),
            defaultAccentRgb = floatArrayOf(0.95f, 0.66f, 0.14f)
        ),
        AvatarHeroPreset(
            id = "ghost",
            name = "GHOST",
            role = "RECON PHANTOM",
            badgeColor = 0xFF90A4AEL,
            profile = AvatarProfile(
                presetId = "ghost",
                bodyType = AvatarBodyType.MALE.name,
                skinTone = AvatarSkinTone.FAIR.name,
                hairStyle = AvatarHairStyle.TACTICAL_BEANIE.name,
                hairColor = AvatarHairColor.JET_BLACK.name,
                facewear = AvatarFacewear.SKULL_MASK.name,
                outfitStyle = AvatarOutfitStyle.COMBAT_JACKET.name
            ),
            defaultJacketRgb = floatArrayOf(0.14f, 0.16f, 0.19f),
            defaultAccentRgb = floatArrayOf(0.82f, 0.88f, 0.94f)
        ),
        AvatarHeroPreset(
            id = "kira",
            name = "KIRA",
            role = "NEON STRIKER",
            badgeColor = 0xFFFF4081L,
            profile = AvatarProfile(
                presetId = "kira",
                bodyType = AvatarBodyType.FEMALE.name,
                skinTone = AvatarSkinTone.FAIR.name,
                hairStyle = AvatarHairStyle.HIGH_PONYTAIL.name,
                hairColor = AvatarHairColor.CRIMSON.name,
                facewear = AvatarFacewear.NONE.name,
                outfitStyle = AvatarOutfitStyle.STREET_BOMBER.name
            ),
            defaultJacketRgb = floatArrayOf(0.74f, 0.14f, 0.24f),
            defaultAccentRgb = floatArrayOf(0.08f, 0.88f, 0.96f)
        ),
        AvatarHeroPreset(
            id = "ronin",
            name = "HAYATO",
            role = "CYBER RONIN",
            badgeColor = 0xFF00E5FFL,
            profile = AvatarProfile(
                presetId = "ronin",
                bodyType = AvatarBodyType.MALE.name,
                skinTone = AvatarSkinTone.OLIVE.name,
                hairStyle = AvatarHairStyle.SPIKY_RONIN.name,
                hairColor = AvatarHairColor.PLATINUM.name,
                facewear = AvatarFacewear.CYBER_VISOR.name,
                outfitStyle = AvatarOutfitStyle.TECH_TRENCH.name
            ),
            defaultJacketRgb = floatArrayOf(0.13f, 0.18f, 0.27f),
            defaultAccentRgb = floatArrayOf(0.06f, 0.86f, 0.98f)
        ),
        AvatarHeroPreset(
            id = "valkyrie",
            name = "VALKYRIE",
            role = "ELITE SNIPER",
            badgeColor = 0xFFBA68C8L,
            profile = AvatarProfile(
                presetId = "valkyrie",
                bodyType = AvatarBodyType.FEMALE.name,
                skinTone = AvatarSkinTone.WARM_TAN.name,
                hairStyle = AvatarHairStyle.STREET_BOB.name,
                hairColor = AvatarHairColor.ASH_BLONDE.name,
                facewear = AvatarFacewear.AVIATOR_SHADES.name,
                outfitStyle = AvatarOutfitStyle.SLEEVELESS_TAC.name
            ),
            defaultJacketRgb = floatArrayOf(0.19f, 0.21f, 0.25f),
            defaultAccentRgb = floatArrayOf(0.84f, 0.42f, 0.96f)
        ),
        AvatarHeroPreset(
            id = "apex",
            name = "CHRONO",
            role = "VANGUARD TECH",
            badgeColor = 0xFF26C6DAL,
            profile = AvatarProfile(
                presetId = "apex",
                bodyType = AvatarBodyType.MALE.name,
                skinTone = AvatarSkinTone.BRONZE.name,
                hairStyle = AvatarHairStyle.SPIKY_RONIN.name,
                hairColor = AvatarHairColor.CYBER_CYAN.name,
                facewear = AvatarFacewear.RESPIRATOR.name,
                outfitStyle = AvatarOutfitStyle.TECH_TRENCH.name
            ),
            defaultJacketRgb = floatArrayOf(0.16f, 0.19f, 0.26f),
            defaultAccentRgb = floatArrayOf(0.08f, 0.92f, 0.84f)
        )
    )

    fun byId(id: String): AvatarHeroPreset =
        HEROES.firstOrNull { it.id == id } ?: HEROES.first()

    fun randomBotProfile(rng: Random): AvatarProfile {
        val isFemale = rng.nextFloat() < 0.42f
        val body = if (isFemale) AvatarBodyType.FEMALE else AvatarBodyType.MALE
        val skin = AvatarSkinTone.entries[rng.nextInt(AvatarSkinTone.entries.size)]
        val hair = if (isFemale) {
            listOf(AvatarHairStyle.HIGH_PONYTAIL, AvatarHairStyle.STREET_BOB, AvatarHairStyle.TACTICAL_BEANIE)[rng.nextInt(3)]
        } else {
            listOf(AvatarHairStyle.UNDERCUT, AvatarHairStyle.SPIKY_RONIN, AvatarHairStyle.BUZZ_FADE, AvatarHairStyle.TACTICAL_BEANIE)[rng.nextInt(4)]
        }
        val hairCol = AvatarHairColor.entries[rng.nextInt(AvatarHairColor.entries.size)]
        val facewear = AvatarFacewear.entries[rng.nextInt(AvatarFacewear.entries.size)]
        val outfit = AvatarOutfitStyle.entries[rng.nextInt(AvatarOutfitStyle.entries.size)]
        return AvatarProfile(
            presetId = "bot",
            bodyType = body.name,
            skinTone = skin.name,
            hairStyle = hair.name,
            hairColor = hairCol.name,
            facewear = facewear.name,
            outfitStyle = outfit.name
        )
    }
}
