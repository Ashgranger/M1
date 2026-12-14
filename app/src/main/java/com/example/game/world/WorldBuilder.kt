package com.example.game.world

import com.example.game.config.AmmoType
import com.example.game.config.AttachmentType
import com.example.game.config.Biome
import com.example.game.config.ConsumableType
import com.example.game.config.GrenadeType
import com.example.game.config.Rarity
import com.example.game.config.WeaponClass
import com.example.game.config.WorldConfig
import com.example.game.entities.BreakableCrate
import com.example.game.entities.BushProp
import com.example.game.entities.ExplosiveBarrel
import com.example.game.entities.LootKind
import com.example.game.entities.VehicleEntity
import com.example.game.entities.VehicleType
import com.example.game.entities.WorldLootItem
import com.example.game.render.MaterialIds
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// SECTION: WORLD & CITY — Dense GTA Downtown, Highways, Bridges & PUBG Outskirts
// ============================================================================

data class PointOfInterest(
    val name: String,
    val x: Float,
    val z: Float,
    val radius: Float,
    val highTierLoot: Boolean = false
)

data class InstancedProp(
    val x: Float,
    val y: Float,
    val z: Float,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
    val rotY: Float,
    val r: Float,
    val g: Float,
    val b: Float
)

data class PitchedRoofSpec(
    val cx: Float,
    val baseY: Float,
    val cz: Float,
    val w: Float,
    val h: Float,
    val d: Float,
    val r: Float,
    val g: Float,
    val b: Float
)

/**
 * Architectural & environmental detail props:
 * kind 0 = Rooftop HVAC chiller unit + fan shroud
 * kind 1 = Rooftop elevator penthouse / stairwell bulkhead
 * kind 2 = Tall steel aviation radio mast + blinking HDR red warning beacon
 * kind 3 = Outskirts brick chimney + stone cap
 * kind 4 = Coastal weathered timber dock pier deck
 * kind 5 = Coastal barnacle-stained timber dock piling
 */
data class WorldDetailProp(
    val x: Float,
    val y: Float,
    val z: Float,
    val sx: Float,
    val sy: Float,
    val sz: Float,
    val rotY: Float,
    val kind: Int
)

class GameWorld(val seed: Int) {
    val roadNetwork = RoadNetwork()
    val terrain = TerrainGenerator(seed, roadNetwork)
    val spatialGrid = SpatialGrid(28f)

    val pois = ArrayList<PointOfInterest>(9)
    val buildingFootprints = ArrayList<CityBlockFootprint>(64)
    val pitchedRoofs = ArrayList<PitchedRoofSpec>(48)
    val detailProps = ArrayList<WorldDetailProp>(220)
    val streetLamps = ArrayList<FloatArray>(48) // x, y, z
    val treeTrunks = ArrayList<InstancedProp>(640)
    val treeCanopies = ArrayList<InstancedProp>(640)
    val rocks = ArrayList<InstancedProp>(300)
    val grassTufts = ArrayList<InstancedProp>(950)
    val bushes = ArrayList<BushProp>(220)
    val crates = ArrayList<BreakableCrate>(140)
    val barrels = ArrayList<ExplosiveBarrel>(90)
    val vehicles = ArrayList<VehicleEntity>(48)
    val lootItems = ArrayList<WorldLootItem>(460)
    val navWaypoints = ArrayList<FloatArray>(128)

    private var nextColliderId = 1
    private var nextLootId = 1

    init {
        buildWorld()
    }

    private fun buildWorld() {
        val rng = Random(seed * 7919 + 42)

        // Named POIs: Central GTA Downtown Metro + 7 PUBG-inspired Outskirts Towns/Military/Farm
        pois.add(PointOfInterest("Downtown Metro", 0f, 0f, 210f, highTierLoot = true))
        pois.add(PointOfInterest("Fort Apex Base", 500f, -60f, 130f, highTierLoot = true))
        pois.add(PointOfInterest("Harbor Docks", -440f, -380f, 115f))
        pois.add(PointOfInterest("Frost Peak", 380f, -360f, 110f))
        pois.add(PointOfInterest("Dust Gulch", 420f, 360f, 115f))
        pois.add(PointOfInterest("Solar Flats", 140f, 490f, 100f))
        pois.add(PointOfInterest("Mire Docks", -430f, 340f, 105f))
        pois.add(PointOfInterest("Red Barn Farm", -125f, 515f, 95f))

        // 1. Build Dense GTA-Style Downtown Metro City (9 city blocks inside 4x4 avenues!)
        buildDowntownMetro(rng)

        // 2. Build Concrete Highway Bridge over Southern River Lake
        buildHighwayBridge(-86f, 315f, -108f, 435f)

        // 3. Build Outskirts POIs (Towns, Military Airstrip Hangars, Shipping Docks, Farm)
        for (poi in pois) {
            if (poi.name == "Downtown Metro") continue
            navWaypoints.add(floatArrayOf(poi.x, poi.z))
            val isMilitary = poi.name == "Fort Apex Base"
            val isFarm = poi.name == "Red Barn Farm"
            val bCount = if (isMilitary) 5 else if (isFarm) 3 else 4

            for (i in 0 until bCount) {
                val angle = (i.toFloat() / bCount) * (2f * PI.toFloat()) + rng.nextFloat() * 0.35f
                val dist = if (i == 0 && isMilitary) 0f else (28f + rng.nextFloat() * (poi.radius * 0.52f))
                val bx = poi.x + cos(angle) * dist
                val bz = poi.z + sin(angle) * dist
                val (roadD, roadHalf) = roadNetwork.distanceToNearestRoad(bx, bz)
                if (roadD < roadHalf + 11f) continue
                val by = terrain.getHeight(bx, bz)
                if (by < 1.3f) continue

                val w = if (isMilitary && i < 2) 20f else if (isFarm && i == 0) 18f else 13f + rng.nextFloat() * 5f
                val d = if (isMilitary && i < 2) 15f else if (isFarm && i == 0) 14f else 11f + rng.nextFloat() * 5f
                val floors = if (isMilitary && i == 2) 2 else 1
                val wallRgb = when {
                    isFarm -> floatArrayOf(0.56f, 0.20f, 0.16f) // Weathered red barn wood
                    isMilitary -> floatArrayOf(0.34f, 0.37f, 0.33f) // Olive military concrete
                    terrain.getBiome(bx, bz) == Biome.DESERT -> floatArrayOf(0.68f, 0.57f, 0.44f) // Sunbaked stucco
                    terrain.getBiome(bx, bz) == Biome.SNOW -> floatArrayOf(0.54f, 0.57f, 0.60f) // Alpine stone
                    else -> floatArrayOf(0.54f, 0.32f, 0.26f) // Brick & plaster town house
                }
                val wallMat = when {
                    isFarm -> MaterialIds.MAT_WOOD_CRATE
                    isMilitary -> MaterialIds.MAT_CONCRETE
                    terrain.getBiome(bx, bz) == Biome.FOREST || terrain.getBiome(bx, bz) == Biome.SWAMP -> MaterialIds.MAT_BRICK_WALL
                    else -> MaterialIds.MAT_CONCRETE
                }
                val usePitchedRoof = !isMilitary
                buildEnterableBuilding(
                    bx, by, bz, w, d, 4.5f, floors, wallRgb, poi.highTierLoot,
                    isDowntown = false, wallMaterialId = wallMat, addPitchedRoof = usePitchedRoof, rng = rng
                )
                navWaypoints.add(floatArrayOf(bx, bz + d * 0.5f + 5f))
            }

            // Environmental Storytelling: Shipping Containers at Docks & Military Base, Fences at Farm!
            if (poi.name == "Harbor Docks" || poi.name == "Mire Docks" || isMilitary) {
                val containerColors = arrayOf(
                    floatArrayOf(0.16f, 0.28f, 0.44f), // Industrial navy blue
                    floatArrayOf(0.56f, 0.22f, 0.17f), // Weathered rust oxide red
                    floatArrayOf(0.24f, 0.33f, 0.22f), // Military olive drab
                    floatArrayOf(0.62f, 0.46f, 0.18f)  // Cargo ochre
                )
                val cCount = if (isMilitary) 6 else 8
                for (ci in 0 until cCount) {
                    val ang = (ci.toFloat() / cCount) * 6.283f + 0.35f
                    val dist = 24f + rng.nextFloat() * (poi.radius * 0.48f)
                    val cx = poi.x + cos(ang) * dist
                    val cz = poi.z + sin(ang) * dist
                    val (rd, rh) = roadNetwork.distanceToNearestRoad(cx, cz)
                    if (rd < rh + 8f) continue
                    val cy = terrain.getHeight(cx, cz)
                    if (cy < 1.3f) continue
                    val alongX = (ci % 2 == 0)
                    val cw = if (alongX) 8.4f else 3.0f
                    val cd = if (alongX) 3.0f else 8.4f
                    val col = containerColors[ci % containerColors.size]
                    // Ground container
                    spatialGrid.add(WorldAabb(nextColliderId++, cx - cw * 0.5f, cy, cz - cd * 0.5f, cx + cw * 0.5f, cy + 3.1f, cz + cd * 0.5f, ColliderKind.BUILDING_WALL, col, materialId = MaterialIds.MAT_CONTAINER))
                    // Occasionally stack a second container on top for real dockyard verticality!
                    if (ci % 3 == 0) {
                        val topCol = containerColors[(ci + 1) % containerColors.size]
                        spatialGrid.add(WorldAabb(nextColliderId++, cx - cw * 0.48f, cy + 3.1f, cz - cd * 0.48f, cx + cw * 0.48f, cy + 6.2f, cz + cd * 0.48f, ColliderKind.BUILDING_WALL, topCol, materialId = MaterialIds.MAT_CONTAINER))
                    }
                }
            }
            if (isMilitary) {
                // Tactical military checkpoint Hesco/concrete bunkers along base perimeter
                val sandCol = floatArrayOf(0.56f, 0.50f, 0.38f)
                for (si in 0 until 6) {
                    val ang = (si / 6f) * 6.283f
                    val sx = poi.x + cos(ang) * 56f
                    val sz = poi.z + sin(ang) * 56f
                    val sy = terrain.getHeight(sx, sz)
                    if (sy > 1.5f) {
                        spatialGrid.add(WorldAabb(nextColliderId++, sx - 3.2f, sy, sz - 0.8f, sx + 3.2f, sy + 1.35f, sz + 0.8f, ColliderKind.VAULTABLE_WALL, sandCol, materialId = MaterialIds.MAT_CONCRETE))
                    }
                }
            }
            if (isFarm) {
                // Rustic timber pasture fencing around Red Barn Farm
                val woodFence = floatArrayOf(0.42f, 0.30f, 0.19f)
                for (fi in -2..2) {
                    val fx = poi.x + fi * 12f
                    val fz = poi.z + 32f
                    val fy = terrain.getHeight(fx, fz)
                    if (fy > 1.2f) {
                        spatialGrid.add(WorldAabb(nextColliderId++, fx - 5.2f, fy, fz - 0.25f, fx + 5.2f, fy + 1.15f, fz + 0.25f, ColliderKind.VAULTABLE_WALL, woodFence, materialId = MaterialIds.MAT_WOOD_CRATE))
                    }
                }
            }

            // Spawn tactical buggies & off-road SUVs near each outskirts POI
            val vCount = if (isMilitary) 3 else 2
            for (v in 0 until vCount) {
                val va = (v.toFloat() / vCount) * 6.283f + rng.nextFloat() * 1.1f
                val vx = poi.x + cos(va) * (poi.radius * 0.56f)
                val vz = poi.z + sin(va) * (poi.radius * 0.56f)
                val vy = terrain.getHeight(vx, vz)
                if (vy > 1.2f) {
                    val vType = if (v == 0 || rng.nextFloat() < 0.65f) VehicleType.BUGGY else VehicleType.SUV
                    val col = pickVehicleColor(vType, isMilitary, rng)
                    vehicles.add(
                        VehicleEntity(
                            id = vehicles.size,
                            x = vx,
                            y = vy,
                            z = vz,
                            yaw = rng.nextFloat() * 6.283f,
                            type = vType,
                            colorRgb = col
                        )
                    )
                }
            }
        }

        // Road & highway AI navigation waypoints + roadside Tactical Buggies for rapid storm rotations
        for (i in 0 until roadNetwork.segments.size) {
            val seg = roadNetwork.segments[i]
            val mx = (seg.x1 + seg.x2) * 0.5f
            val mz = (seg.z1 + seg.z2) * 0.5f
            navWaypoints.add(floatArrayOf(mx, mz))
            if (!roadNetwork.isInsideDowntown(mx, mz) && i % 2 == 0) {
                val segDx = seg.x2 - seg.x1
                val segDz = seg.z2 - seg.z1
                val segYaw = atan2(segDx, segDz)
                // Park neatly on the right shoulder of the road
                val perpX = -cos(segYaw) * (seg.width * 0.45f + 2.2f)
                val perpZ = sin(segYaw) * (seg.width * 0.45f + 2.2f)
                val bx = mx + perpX
                val bz = mz + perpZ
                val by = terrain.getHeight(bx, bz)
                if (by > 1.35f) {
                    vehicles.add(
                        VehicleEntity(
                            id = vehicles.size,
                            x = bx,
                            y = by,
                            z = bz,
                            yaw = segYaw,
                            type = VehicleType.BUGGY,
                            colorRgb = pickVehicleColor(VehicleType.BUGGY, false, rng)
                        )
                    )
                }
            }
        }

        // Scatter Assault Speedboats around island coastlines, Harbor/Mire Docks, and inland lakes
        spawnCoastalAndLakeSpeedboats(rng)

        // Build weathered timber coastal piers & lake jetties extending into navigable water
        buildCoastalPiers()

        // Instanced Trees (~580) strictly outside Downtown Metro & paved road corridors
        var attempts = 0
        while (treeTrunks.size < 580 && attempts < 3200) {
            attempts++
            val tx = (rng.nextFloat() * 2f - 1f) * 860f
            val tz = (rng.nextFloat() * 2f - 1f) * 860f
            if (roadNetwork.isInsideDowntown(tx, tz)) continue
            val (rd, rh) = roadNetwork.distanceToNearestRoad(tx, tz)
            if (rd < rh + 7f) continue
            val ty = terrain.getHeight(tx, tz)
            if (ty < 1.8f || isInsidePoiCore(tx, tz, 0.68f)) continue
            val biome = terrain.getBiome(tx, tz)
            if (biome == Biome.DESERT && rng.nextFloat() > 0.18f) continue

            val scale = 0.9f + rng.nextFloat() * 0.85f
            val trunkH = 4.5f * scale
            val canopyR = 2.7f * scale
            val trunkRgb = floatArrayOf(0.32f, 0.23f, 0.15f)
            val canopyRgb = when (biome) {
                Biome.FOREST -> floatArrayOf(0.18f, 0.34f + rng.nextFloat() * 0.08f, 0.16f)
                Biome.DESERT -> floatArrayOf(0.28f, 0.36f, 0.19f)
                Biome.SNOW -> floatArrayOf(0.58f, 0.66f, 0.68f)
                Biome.SWAMP -> floatArrayOf(0.20f, 0.27f, 0.15f)
                Biome.WATER -> floatArrayOf(0.18f, 0.32f, 0.16f)
            }
            treeTrunks.add(InstancedProp(tx, ty + trunkH * 0.5f, tz, 0.60f * scale, trunkH, 0.60f * scale, rng.nextFloat() * 6.28f, trunkRgb[0], trunkRgb[1], trunkRgb[2]))
            treeCanopies.add(InstancedProp(tx, ty + trunkH + canopyR * 0.6f, tz, canopyR, canopyR * 1.55f, canopyR, rng.nextFloat() * 6.28f, canopyRgb[0], canopyRgb[1], canopyRgb[2]))
            spatialGrid.add(
                WorldAabb(
                    nextColliderId++, tx - 0.5f * scale, ty, tz - 0.5f * scale,
                    tx + 0.5f * scale, ty + trunkH, tz + 0.5f * scale,
                    ColliderKind.TREE_TRUNK, trunkRgb
                )
            )
        }

        // Instanced Rocks (~270) outside roads & downtown
        attempts = 0
        while (rocks.size < 270 && attempts < 1600) {
            attempts++
            val rx = (rng.nextFloat() * 2f - 1f) * 860f
            val rz = (rng.nextFloat() * 2f - 1f) * 860f
            if (roadNetwork.isInsideDowntown(rx, rz)) continue
            val (rd, rh) = roadNetwork.distanceToNearestRoad(rx, rz)
            if (rd < rh + 6f) continue
            val ry = terrain.getHeight(rx, rz)
            if (ry < 1.3f || isInsidePoiCore(rx, rz, 0.5f)) continue
            val sx = 1.6f + rng.nextFloat() * 2.8f
            val sy = 1.2f + rng.nextFloat() * 2.2f
            val sz = 1.6f + rng.nextFloat() * 2.8f
            val shade = 0.36f + rng.nextFloat() * 0.14f
            rocks.add(InstancedProp(rx, ry + sy * 0.42f, rz, sx, sy, sz, rng.nextFloat() * 6.28f, shade, shade * 0.99f, shade * 0.96f))
            spatialGrid.add(
                WorldAabb(
                    nextColliderId++, rx - sx * 0.45f, ry, rz - sz * 0.45f,
                    rx + sx * 0.45f, ry + sy * 0.85f, rz + sz * 0.45f,
                    ColliderKind.ROCK, floatArrayOf(shade, shade, shade)
                )
            )
        }

        // Concealment Bushes (~200)
        attempts = 0
        while (bushes.size < 200 && attempts < 1000) {
            attempts++
            val bx = (rng.nextFloat() * 2f - 1f) * 840f
            val bz = (rng.nextFloat() * 2f - 1f) * 840f
            if (roadNetwork.isInsideDowntown(bx, bz)) continue
            val (rd, rh) = roadNetwork.distanceToNearestRoad(bx, bz)
            if (rd < rh + 4f) continue
            val by = terrain.getHeight(bx, bz)
            if (by < 1.5f) continue
            bushes.add(BushProp(bx, by, bz, 2.2f + rng.nextFloat() * 0.6f))
        }

        // Instanced 3D Wind-Swaying Meadow Grass Clumps (~900) across hills, fields & outskirts
        attempts = 0
        while (grassTufts.size < 900 && attempts < 3600) {
            attempts++
            val gx = (rng.nextFloat() * 2f - 1f) * 830f
            val gz = (rng.nextFloat() * 2f - 1f) * 830f
            if (roadNetwork.isInsideDowntown(gx, gz)) continue
            val (rd, rh) = roadNetwork.distanceToNearestRoad(gx, gz)
            if (rd < rh + 3.2f) continue
            val gy = terrain.getHeight(gx, gz)
            if (gy < 1.4f) continue
            val biome = terrain.getBiome(gx, gz)
            if (biome == Biome.SNOW || (biome == Biome.DESERT && rng.nextFloat() > 0.25f)) continue
            val sc = 0.85f + rng.nextFloat() * 0.85f
            val (gr, gg, gb) = when (biome) {
                Biome.DESERT -> Triple(0.46f, 0.42f, 0.22f)
                Biome.SWAMP -> Triple(0.22f, 0.30f, 0.16f)
                else -> Triple(0.24f + rng.nextFloat() * 0.08f, 0.39f + rng.nextFloat() * 0.10f, 0.17f)
            }
            grassTufts.add(InstancedProp(gx, gy - 0.04f, gz, sc * 1.15f, sc * 0.78f, sc * 1.15f, rng.nextFloat() * 6.283f, gr, gg, gb))
        }

        // Outdoor Breakable Crates & Explosive Red Barrels around POIs & city alleys
        for (i in 0 until 72) {
            val poi = pois[i % pois.size]
            val ang = rng.nextFloat() * 6.28f
            val dist = 16f + rng.nextFloat() * (poi.radius * 0.72f)
            val cx = poi.x + cos(ang) * dist
            val cz = poi.z + sin(ang) * dist
            val (rd, rh) = roadNetwork.distanceToNearestRoad(cx, cz)
            if (rd < rh + 2.5f) continue
            val cy = terrain.getHeight(cx, cz)
            if (cy < 1.2f) continue
            addCrate(cx, cy, cz)
        }
        for (i in 0 until 64) {
            val poi = pois[i % pois.size]
            val ang = rng.nextFloat() * 6.28f
            val dist = 14f + rng.nextFloat() * (poi.radius * 0.78f)
            val bx = poi.x + cos(ang) * dist
            val bz = poi.z + sin(ang) * dist
            val (rd, rh) = roadNetwork.distanceToNearestRoad(bx, bz)
            if (rd < rh + 2.5f) continue
            val by = terrain.getHeight(bx, bz)
            if (by < 1.2f) continue
            addBarrel(bx, by, bz)
        }
    }

    private fun buildDowntownMetro(rng: Random) {
        val baseY = roadNetwork.downtownElevation
        val av = roadNetwork.downtownAvenues // -180, -60, 60, 180
        val sidewalkRgb = floatArrayOf(0.56f, 0.57f, 0.58f)

        // Urban architectural material palette (GTA Los Santos / PUBG Yasnaya)
        val glassTowerRgb = floatArrayOf(0.28f, 0.38f, 0.46f)
        val concreteMidRgb = floatArrayOf(0.62f, 0.60f, 0.56f)
        val redBrickRgb = floatArrayOf(0.55f, 0.29f, 0.24f)
        val slateOfficeRgb = floatArrayOf(0.36f, 0.39f, 0.42f)
        val tanStuccoRgb = floatArrayOf(0.68f, 0.62f, 0.52f)

        // 9 City Blocks bounded by avenues
        for (bxIdx in 0 until av.size - 1) {
            for (bzIdx in 0 until av.size - 1) {
                val blockMinX = av[bxIdx] + 10.5f
                val blockMaxX = av[bxIdx + 1] - 10.5f
                val blockMinZ = av[bzIdx] + 10.5f
                val blockMaxZ = av[bzIdx + 1] - 10.5f
                val blockCx = (blockMinX + blockMaxX) * 0.5f
                val blockCz = (blockMinZ + blockMaxZ) * 0.5f

                // Raised concrete sidewalk slab for the entire city block
                spatialGrid.add(
                    WorldAabb(
                        nextColliderId++, blockMinX, baseY - 0.5f, blockMinZ,
                        blockMaxX, baseY + 0.22f, blockMaxZ,
                        ColliderKind.BUILDING_FLOOR, sidewalkRgb
                    )
                )

                // Place 4 streetlamps at block corners
                streetLamps.add(floatArrayOf(blockMinX + 1.5f, baseY + 0.22f, blockMinZ + 1.5f))
                streetLamps.add(floatArrayOf(blockMaxX - 1.5f, baseY + 0.22f, blockMaxZ - 1.5f))

                // Central Plaza Block (1,1): High-rise financial tower + tactical cover plaza
                val isCenterBlock = (bxIdx == 1 && bzIdx == 1)
                if (isCenterBlock) {
                    buildEnterableBuilding(
                        blockCx, baseY + 0.22f, blockCz, 28f, 24f, 4.8f, floors = 4,
                        wallRgb = glassTowerRgb, highTier = true, isDowntown = true, wallMaterialId = MaterialIds.MAT_GLASS_TOWER, rng = rng
                    )
                    // Tactical concrete jersey barriers & cover walls around financial plaza
                    spatialGrid.add(WorldAabb(nextColliderId++, blockCx - 22f, baseY + 0.22f, blockCz - 5f, blockCx - 20.8f, baseY + 1.32f, blockCz + 5f, ColliderKind.VAULTABLE_WALL, concreteMidRgb, materialId = MaterialIds.MAT_CONCRETE))
                    spatialGrid.add(WorldAabb(nextColliderId++, blockCx + 20.8f, baseY + 0.22f, blockCz - 5f, blockCx + 22f, baseY + 1.32f, blockCz + 5f, ColliderKind.VAULTABLE_WALL, concreteMidRgb, materialId = MaterialIds.MAT_CONCRETE))
                    spatialGrid.add(WorldAabb(nextColliderId++, blockCx - 6f, baseY + 0.22f, blockCz + 19f, blockCx + 6f, baseY + 1.25f, blockCz + 20.1f, ColliderKind.VAULTABLE_WALL, concreteMidRgb, materialId = MaterialIds.MAT_CONCRETE))
                } else {
                    // Dense 2-to-3 building urban block (glass skyscrapers, brick apartments, concrete offices)
                    val b1x = blockCx - 22f
                    val b1z = blockCz - 18f
                    val b2x = blockCx + 21f
                    val b2z = blockCz + 17f
                    val (mat1, matId1) = when ((bxIdx + bzIdx) % 4) {
                        0 -> redBrickRgb to MaterialIds.MAT_BRICK_WALL
                        1 -> glassTowerRgb to MaterialIds.MAT_GLASS_TOWER
                        2 -> slateOfficeRgb to MaterialIds.MAT_GLASS_TOWER
                        else -> tanStuccoRgb to MaterialIds.MAT_CONCRETE
                    }
                    val (mat2, matId2) = when ((bxIdx * 2 + bzIdx) % 3) {
                        0 -> glassTowerRgb to MaterialIds.MAT_GLASS_TOWER
                        1 -> redBrickRgb to MaterialIds.MAT_BRICK_WALL
                        else -> concreteMidRgb to MaterialIds.MAT_CONCRETE
                    }
                    buildEnterableBuilding(b1x, baseY + 0.22f, b1z, 22f, 18f, 4.6f, floors = 2, wallRgb = mat1, highTier = true, isDowntown = true, wallMaterialId = matId1, rng = rng)
                    buildEnterableBuilding(b2x, baseY + 0.22f, b2z, 20f, 18f, 4.5f, floors = if ((bxIdx + bzIdx) % 2 == 0) 2 else 1, wallRgb = mat2, highTier = false, isDowntown = true, wallMaterialId = matId2, rng = rng)
                }

                // Parked city vehicle (alternating Tactical SUV & agile Buggy) along the avenue curb
                if ((bxIdx + bzIdx) % 2 == 0) {
                    val vx = av[bxIdx] + 4.5f
                    val vz = blockCz
                    val cityType = if (bxIdx == 1 || bzIdx == 1) VehicleType.BUGGY else VehicleType.SUV
                    vehicles.add(
                        VehicleEntity(
                            id = vehicles.size,
                            x = vx,
                            y = baseY,
                            z = vz,
                            yaw = 0f,
                            type = cityType,
                            colorRgb = pickVehicleColor(cityType, false, rng)
                        )
                    )
                }
                navWaypoints.add(floatArrayOf(blockCx, av[bzIdx]))
            }
        }
    }

    private fun buildHighwayBridge(x1: Float, z1: Float, x2: Float, z2: Float) {
        val deckY = 4.2f
        val minX = minOf(x1, x2) - 8f
        val maxX = maxOf(x1, x2) + 8f
        val minZ = minOf(z1, z2)
        val maxZ = maxOf(z1, z2)
        val concrete = floatArrayOf(0.46f, 0.47f, 0.49f)
        val rail = floatArrayOf(0.34f, 0.36f, 0.38f)
        val pierCol = floatArrayOf(0.38f, 0.39f, 0.40f)
        // Walkable / drivable concrete bridge span
        spatialGrid.add(WorldAabb(nextColliderId++, minX, deckY - 1.15f, minZ, maxX, deckY, maxZ, ColliderKind.BUILDING_FLOOR, concrete, materialId = MaterialIds.MAT_CONCRETE))
        // Side concrete guardrails (vaultable)
        spatialGrid.add(WorldAabb(nextColliderId++, minX, deckY, minZ, minX + 0.65f, deckY + 1.15f, maxZ, ColliderKind.VAULTABLE_WALL, rail, materialId = MaterialIds.MAT_CONCRETE))
        spatialGrid.add(WorldAabb(nextColliderId++, maxX - 0.65f, deckY, minZ, maxX, deckY + 1.15f, maxZ, ColliderKind.VAULTABLE_WALL, rail, materialId = MaterialIds.MAT_CONCRETE))
        // Realistic heavy reinforced concrete bridge piers extending into the river water
        val pierCount = 4
        for (p in 0 until pierCount) {
            val pz = minZ + (maxZ - minZ) * ((p + 0.5f) / pierCount)
            spatialGrid.add(WorldAabb(nextColliderId++, minX + 1.2f, -4.5f, pz - 1.3f, minX + 3.6f, deckY - 1.1f, pz + 1.3f, ColliderKind.BUILDING_WALL, pierCol, materialId = MaterialIds.MAT_CONCRETE))
            spatialGrid.add(WorldAabb(nextColliderId++, maxX - 3.6f, -4.5f, pz - 1.3f, maxX - 1.2f, deckY - 1.1f, pz + 1.3f, ColliderKind.BUILDING_WALL, pierCol, materialId = MaterialIds.MAT_CONCRETE))
        }
    }

    private fun spawnCoastalAndLakeSpeedboats(rng: Random) {
        // 1. 12 Perimeter Coastal Speedboats moored just off the island beaches facing outward
        val coastCount = 12
        for (i in 0 until coastCount) {
            val ang = (i.toFloat() / coastCount) * (2f * PI.toFloat()) + 0.14f
            val dirX = cos(ang)
            val dirZ = sin(ang)
            // Walk outward from 560m toward 920m to locate exact shoreline water shelf (-1.5m .. -0.35m)
            var r = 560f
            var placed = false
            while (r <= 920f) {
                val x = dirX * r
                val z = dirZ * r
                val h = terrain.getHeight(x, z)
                if (h <= WorldConfig.WATER_LEVEL - 0.45f && h >= WorldConfig.WATER_LEVEL - 2.6f) {
                    // Verify deeper navigable water slightly further out
                    val outerH = terrain.getHeight(dirX * (r + 14f), dirZ * (r + 14f))
                    if (outerH < WorldConfig.WATER_LEVEL - 0.8f) {
                        val yawOut = atan2(dirX, dirZ) + (rng.nextFloat() - 0.5f) * 0.45f
                        vehicles.add(
                            VehicleEntity(
                                id = vehicles.size,
                                x = x,
                                y = WorldConfig.WATER_LEVEL,
                                z = z,
                                yaw = yawOut,
                                type = VehicleType.SPEEDBOAT,
                                colorRgb = pickVehicleColor(VehicleType.SPEEDBOAT, false, rng)
                            )
                        )
                        placed = true
                        break
                    }
                }
                r += 8f
            }
            if (!placed) {
                val fx = dirX * 790f
                val fz = dirZ * 790f
                if (terrain.getHeight(fx, fz) < WorldConfig.WATER_LEVEL - 0.3f) {
                    vehicles.add(
                        VehicleEntity(
                            id = vehicles.size,
                            x = fx,
                            y = WorldConfig.WATER_LEVEL,
                            z = fz,
                            yaw = atan2(dirX, dirZ),
                            type = VehicleType.SPEEDBOAT,
                            colorRgb = pickVehicleColor(VehicleType.SPEEDBOAT, false, rng)
                        )
                    )
                }
            }
        }

        // 2. Inland Lakes & Southern River Bay Speedboats (moored near shorelines for quick water crossings)
        for (lakeIdx in terrain.lakes.indices) {
            val lake = terrain.lakes[lakeIdx]
            val lcx = lake[0]
            val lcz = lake[1]
            val lRad = lake[2]
            val boatsPerLake = if (lakeIdx == 0) 2 else 1
            for (b in 0 until boatsPerLake) {
                val shoreAng = (b * PI.toFloat()) + 0.65f + lakeIdx * 1.1f
                val dirX = cos(shoreAng)
                val dirZ = sin(shoreAng)
                // Walk inward from rim toward lake center to find shallow moorage
                var dist = lRad * 1.15f
                while (dist >= lRad * 0.25f) {
                    val bx = lcx + dirX * dist
                    val bz = lcz + dirZ * dist
                    val h = terrain.getHeight(bx, bz)
                    if (h <= WorldConfig.WATER_LEVEL - 0.45f) {
                        val yawTowardCenter = atan2(lcx - bx, lcz - bz)
                        vehicles.add(
                            VehicleEntity(
                                id = vehicles.size,
                                x = bx,
                                y = WorldConfig.WATER_LEVEL,
                                z = bz,
                                yaw = yawTowardCenter,
                                type = VehicleType.SPEEDBOAT,
                                colorRgb = pickVehicleColor(VehicleType.SPEEDBOAT, false, rng)
                            )
                        )
                        break
                    }
                    dist -= 4f
                }
            }
        }
    }

    /** Builds weathered wooden coastal piers & lake jetties with timber pilings and walkable dock planks. */
    private fun buildCoastalPiers() {
        // Place coastal piers along 6 strategic bay headings (Harbor Docks NW, Mire Docks SW, East, North, South, NE)
        val pierHeadings = floatArrayOf(
            -2.42f, // Harbor Docks NW bay
            2.38f,  // Mire Docks SW bay
            -0.55f, // NE cove near Fort Apex
            0.78f,  // SE desert coast
            1.65f,  // Southern bay
            -1.48f  // Northern alpine cove
        )
        val dockWoodRgb = floatArrayOf(0.42f, 0.31f, 0.21f)
        for (ang in pierHeadings) {
            val dirX = cos(ang)
            val dirZ = sin(ang)
            // Walk outward from 520m to locate exact shoreline transition
            var r = 520f
            while (r <= 890f) {
                val sx = dirX * r
                val sz = dirZ * r
                val h = terrain.getHeight(sx, sz)
                if (h <= WorldConfig.WATER_LEVEL + 0.35f) {
                    val dockY = WorldConfig.WATER_LEVEL + 0.92f
                    val yaw = atan2(dirX, dirZ)
                    val pierLength = 22f
                    val pierWidth = 4.2f
                    // Walkable timber deck starting slightly onshore and projecting out into the bay
                    val startR = r - 5f
                    val midR = startR + pierLength * 0.5f
                    val mx = dirX * midR
                    val mz = dirZ * midR
                    detailProps.add(WorldDetailProp(mx, dockY, mz, pierWidth, 0.28f, pierLength, yaw, kind = 4))
                    // Walkable AABB segments along pier so player can run out onto the dock
                    val segs = 4
                    val segLen = pierLength / segs
                    for (s in 0 until segs) {
                        val sr = startR + (s + 0.5f) * segLen
                        val px = dirX * sr
                        val pz = dirZ * sr
                        spatialGrid.add(
                            WorldAabb(
                                nextColliderId++,
                                px - 2.2f, dockY - 0.28f, pz - 2.2f,
                                px + 2.2f, dockY + 0.14f, pz + 2.2f,
                                ColliderKind.BUILDING_FLOOR,
                                dockWoodRgb,
                                materialId = MaterialIds.MAT_WOOD_CRATE
                            )
                        )
                    }
                    // Heavy timber support pilings + mooring bollards on both sides of the pier
                    val perpX = -dirZ
                    val perpZ = dirX
                    for (pIdx in 0..4) {
                        val pr = startR + 1.5f + pIdx * ((pierLength - 3f) / 4f)
                        for (side in floatArrayOf(-1.82f, 1.82f)) {
                            val px = dirX * pr + perpX * side
                            val pz = dirZ * pr + perpZ * side
                            val bedY = terrain.getHeight(px, pz).coerceAtMost(WorldConfig.WATER_LEVEL - 1.2f)
                            val postH = (dockY + 0.72f) - bedY
                            detailProps.add(
                                WorldDetailProp(
                                    px, bedY + postH * 0.5f, pz,
                                    0.32f, postH, 0.32f,
                                    0f, kind = 5
                                )
                            )
                        }
                    }
                    break
                }
                r += 7f
            }
        }
    }

    private fun pickVehicleColor(type: VehicleType, military: Boolean, rng: Random): FloatArray = when (type) {
        VehicleType.BUGGY -> when {
            military -> floatArrayOf(0.32f, 0.37f, 0.24f) // Recon olive buggy
            else -> when (rng.nextInt(5)) {
                0 -> floatArrayOf(0.76f, 0.56f, 0.14f) // Hazard rally amber-yellow
                1 -> floatArrayOf(0.68f, 0.58f, 0.38f) // Desert tactical sand
                2 -> floatArrayOf(0.70f, 0.24f, 0.14f) // Baja burnt orange
                3 -> floatArrayOf(0.24f, 0.27f, 0.30f) // Stealth matte slate
                else -> floatArrayOf(0.28f, 0.38f, 0.26f) // Ranger forest green
            }
        }
        VehicleType.SPEEDBOAT -> when (rng.nextInt(4)) {
            0 -> floatArrayOf(0.84f, 0.88f, 0.92f) // Maritime Arctic white
            1 -> floatArrayOf(0.78f, 0.24f, 0.14f) // Coast Guard rescue orange-red
            2 -> floatArrayOf(0.18f, 0.34f, 0.52f) // Naval interceptor blue
            else -> floatArrayOf(0.26f, 0.32f, 0.36f) // Spec-Ops stealth slate
        }
        VehicleType.SUV -> when {
            military -> floatArrayOf(0.28f, 0.33f, 0.23f) // Military olive drab
            else -> when (rng.nextInt(5)) {
                0 -> floatArrayOf(0.18f, 0.20f, 0.24f) // Matte charcoal SUV
                1 -> floatArrayOf(0.58f, 0.18f, 0.16f) // Crimson cruiser
                2 -> floatArrayOf(0.76f, 0.74f, 0.70f) // Urban white truck
                3 -> floatArrayOf(0.22f, 0.34f, 0.46f) // Steel blue SUV
                else -> floatArrayOf(0.62f, 0.50f, 0.28f) // Desert tan 4x4
            }
        }
    }

    private fun isInsidePoiCore(x: Float, z: Float, factor: Float): Boolean {
        for (p in pois) {
            val dx = x - p.x
            val dz = z - p.z
            val r = p.radius * factor
            if (dx * dx + dz * dz < r * r) return true
        }
        return false
    }

    private fun buildEnterableBuilding(
        cx: Float, baseY: Float, cz: Float,
        w: Float, d: Float, floorH: Float,
        floors: Int,
        wallRgb: FloatArray,
        highTier: Boolean,
        isDowntown: Boolean,
        wallMaterialId: Int = MaterialIds.MAT_CONCRETE,
        addPitchedRoof: Boolean = false,
        rng: Random
    ) {
        val hw = w * 0.5f
        val hd = d * 0.5f
        val t = 0.55f
        val floorRgb = floatArrayOf(0.32f, 0.33f, 0.35f)
        val roofRgb = floatArrayOf(0.24f, 0.25f, 0.28f)
        val trimRgb = floatArrayOf(wallRgb[0] * 0.72f, wallRgb[1] * 0.72f, wallRgb[2] * 0.75f)

        buildingFootprints.add(CityBlockFootprint(cx - hw, cz - hd, cx + hw, cz + hd, isDowntown))

        val groundTop = baseY + 0.45f
        spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, baseY - 2.5f, cz - hd, cx + hw, groundTop, cz + hd, ColliderKind.BUILDING_FLOOR, floorRgb, materialId = MaterialIds.MAT_CONCRETE))

        val doorHalf = 1.55f
        var curFloorY = groundTop

        for (f in 0 until floors) {
            val wallTop = curFloorY + floorH
            val winBottom = curFloorY + 1.15f
            val winTop = curFloorY + 2.75f

            // South & North walls with entry doorways on ground floor / windows above
            if (f == 0) {
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz + hd - t, cx - doorHalf, wallTop, cz + hd, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx + doorHalf, curFloorY, cz + hd - t, cx + hw, wallTop, cz + hd, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx - doorHalf, curFloorY + 2.9f, cz + hd - t, cx + doorHalf, wallTop, cz + hd, ColliderKind.BUILDING_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))

                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - hd, cx - doorHalf, wallTop, cz - hd + t, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx + doorHalf, curFloorY, cz - hd, cx + hw, wallTop, cz - hd + t, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx - doorHalf, curFloorY + 2.9f, cz - hd, cx + doorHalf, wallTop, cz - hd + t, ColliderKind.BUILDING_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))
            } else {
                // Upper floor panoramic tactical windows
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz + hd - t, cx + hw, winBottom, cz + hd, ColliderKind.VAULTABLE_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, winTop, cz + hd - t, cx + hw, wallTop, cz + hd, ColliderKind.BUILDING_WALL, trimRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - hd, cx + hw, winBottom, cz - hd + t, ColliderKind.VAULTABLE_WALL, wallRgb, materialId = wallMaterialId))
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, winTop, cz - hd, cx + hw, wallTop, cz - hd + t, ColliderKind.BUILDING_WALL, trimRgb, materialId = wallMaterialId))
            }

            // East & West walls with windows
            spatialGrid.add(WorldAabb(nextColliderId++, cx + hw - t, curFloorY, cz - hd, cx + hw, wallTop, cz - 1.8f, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx + hw - t, curFloorY, cz + 1.8f, cx + hw, wallTop, cz + hd, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx + hw - t, curFloorY, cz - 1.8f, cx + hw, winBottom, cz + 1.8f, ColliderKind.VAULTABLE_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx + hw - t, winTop, cz - 1.8f, cx + hw, wallTop, cz + 1.8f, ColliderKind.BUILDING_WALL, trimRgb, materialId = wallMaterialId))

            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - hd, cx - hw + t, wallTop, cz - 1.8f, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz + 1.8f, cx - hw + t, wallTop, cz + hd, ColliderKind.BUILDING_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - 1.8f, cx - hw + t, winBottom, cz + 1.8f, ColliderKind.VAULTABLE_WALL, wallRgb, materialId = wallMaterialId))
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, winTop, cz - 1.8f, cx - hw + t, wallTop, cz + 1.8f, ColliderKind.BUILDING_WALL, trimRgb, materialId = wallMaterialId))

            // Interior loot room partition on ground floor
            if (f == 0) {
                spatialGrid.add(WorldAabb(nextColliderId++, cx - hw + t, curFloorY, cz - 0.3f, cx - 1.2f, wallTop - 0.1f, cz + 0.3f, ColliderKind.BUILDING_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))
            }

            // Ceiling / next floor slab with exterior architectural ledge cornice overhang!
            val nextTop = wallTop + 0.44f
            val overhang = if (isDowntown) 0.35f else 0.22f
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw - overhang, wallTop, cz - hd - overhang, cx + hw + overhang, nextTop, cz + hd + overhang, ColliderKind.BUILDING_FLOOR, if (f == floors - 1) roofRgb else floorRgb, materialId = MaterialIds.MAT_CONCRETE))

            // Exterior stairwell ramp connecting each floor cleanly up to the roof!
            val rampSide = if (f % 2 == 0) 1 else -1
            if (rampSide == 1) {
                spatialGrid.add(
                    WorldAabb(
                        nextColliderId++, cx + hw, curFloorY - 0.2f, cz - 1.8f,
                        cx + hw + 6.5f, nextTop, cz + 1.8f, ColliderKind.RAMP, floorRgb, rampAxis = -1, materialId = MaterialIds.MAT_CONCRETE
                    )
                )
            } else {
                spatialGrid.add(
                    WorldAabb(
                        nextColliderId++, cx - hw - 6.5f, curFloorY - 0.2f, cz - 1.8f,
                        cx - hw, nextTop, cz + 1.8f, ColliderKind.RAMP, floorRgb, rampAxis = 1, materialId = MaterialIds.MAT_CONCRETE
                    )
                )
            }

            // Loot spawns per floor
            spawnRandomLoot(cx - hw * 0.45f, curFloorY + 0.35f, cz - hd * 0.42f, highTier, rng)
            spawnRandomLoot(cx + hw * 0.42f, curFloorY + 0.35f, cz + hd * 0.38f, highTier, rng)
            curFloorY = nextTop
        }

        // Rooftop: gabled pitched shingle roof + brick chimney for outskirts houses/barns, or sniper parapet + 3D HVAC + penthouse + blinking aviation mast for Downtown & Military
        if (addPitchedRoof) {
            val biome = terrain.getBiome(cx, cz)
            val roofH = if (w > 16f) 3.4f else 2.55f
            val (rr, rg, rb) = when {
                wallMaterialId == MaterialIds.MAT_WOOD_CRATE -> Triple(0.26f, 0.24f, 0.23f) // Weathered barn slate/tin
                biome == Biome.DESERT -> Triple(0.56f, 0.30f, 0.21f) // Terracotta clay tile
                biome == Biome.SNOW -> Triple(0.32f, 0.36f, 0.40f) // Alpine dark slate
                else -> Triple(0.36f, 0.26f, 0.22f) // Rustic weathered brown-charcoal shingle
            }
            pitchedRoofs.add(PitchedRoofSpec(cx, curFloorY - 0.04f, cz, w + 1.15f, roofH, d + 1.15f, rr, rg, rb))
            // Realistic masonry brick chimney rising cleanly through one roof slope (skip red barns)
            if (wallMaterialId != MaterialIds.MAT_WOOD_CRATE) {
                val chimX = cx + hw * 0.38f
                val chimZ = cz - hd * 0.28f
                val chimH = roofH + 1.35f
                detailProps.add(WorldDetailProp(chimX, curFloorY + chimH * 0.5f, chimZ, 1.05f, chimH, 1.05f, 0f, kind = 3))
            }
            // Keep extra loot inside the house so it is always reachable
            spawnRandomLoot(cx, groundTop + 0.35f, cz, highTier, rng)
        } else {
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - hd, cx + hw, curFloorY + 1.08f, cz - hd + 0.45f, ColliderKind.VAULTABLE_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz + hd - 0.45f, cx + hw, curFloorY + 1.08f, cz + hd, ColliderKind.VAULTABLE_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))
            spatialGrid.add(WorldAabb(nextColliderId++, cx - hw, curFloorY, cz - hd + 0.45f, cx - hw + 0.45f, curFloorY + 1.08f, cz + hd - 0.45f, ColliderKind.VAULTABLE_WALL, trimRgb, materialId = MaterialIds.MAT_CONCRETE))
            if (isDowntown) {
                val hvacRgb = floatArrayOf(0.42f, 0.45f, 0.48f)
                // Twin commercial HVAC rooftop chiller units with 3D exhaust fan shrouds
                val h1x = cx - hw * 0.50f; val h1z = cz - hd * 0.46f
                spatialGrid.add(WorldAabb(nextColliderId++, h1x - 1.5f, curFloorY, h1z - 1.15f, h1x + 1.5f, curFloorY + 1.55f, h1z + 1.15f, ColliderKind.BUILDING_WALL, hvacRgb, materialId = MaterialIds.MAT_GUNMETAL))
                detailProps.add(WorldDetailProp(h1x, curFloorY + 1.55f, h1z, 3.0f, 0.32f, 2.3f, 0f, kind = 0))

                val h2x = cx + hw * 0.32f; val h2z = cz - hd * 0.44f
                spatialGrid.add(WorldAabb(nextColliderId++, h2x - 1.1f, curFloorY, h2z - 0.95f, h2x + 1.1f, curFloorY + 1.30f, h2z + 0.95f, ColliderKind.BUILDING_WALL, hvacRgb, materialId = MaterialIds.MAT_GUNMETAL))
                detailProps.add(WorldDetailProp(h2x, curFloorY + 1.30f, h2z, 2.2f, 0.28f, 1.9f, 0f, kind = 0))

                // Rooftop elevator stairwell penthouse on larger downtown structures
                if (w >= 20f) {
                    val px = cx - hw * 0.16f; val pz = cz + hd * 0.44f
                    detailProps.add(WorldDetailProp(px, curFloorY + 1.65f, pz, 4.6f, 3.3f, 3.8f, 0f, kind = 1))
                }
                // Tall steel aviation radio mast with pulsing HDR red warning beacon on multi-story towers
                if (floors >= 2) {
                    val mastH = if (floors >= 4) 11.5f else 6.8f
                    detailProps.add(WorldDetailProp(cx + hw * 0.60f, curFloorY, cz + hd * 0.52f, 0.36f, mastH, 0.36f, 0f, kind = 2))
                }
            } else {
                // Military bunker / Fort Apex rooftop communications mast & HVAC chiller
                detailProps.add(WorldDetailProp(cx - hw * 0.42f, curFloorY + 0.72f, cz - hd * 0.40f, 2.4f, 1.45f, 1.8f, 0f, kind = 0))
                if (floors >= 2 || w >= 19f) {
                    detailProps.add(WorldDetailProp(cx + hw * 0.52f, curFloorY, cz + hd * 0.45f, 0.34f, 7.6f, 0.34f, 0f, kind = 2))
                }
            }
            spawnRandomLoot(cx, curFloorY + 0.35f, cz, highTier, rng)
        }

        if (rng.nextFloat() < 0.6f) {
            addCrate(cx + hw * 0.42f, groundTop, cz - hd * 0.42f)
        }
    }

    private fun addCrate(x: Float, y: Float, z: Float) {
        val cid = nextColliderId++
        val crateId = crates.size
        val col = floatArrayOf(0.50f, 0.36f, 0.21f)
        spatialGrid.add(WorldAabb(cid, x - 0.75f, y, z - 0.75f, x + 0.75f, y + 1.35f, z + 0.75f, ColliderKind.CRATE, col, entityRefId = crateId, materialId = MaterialIds.MAT_WOOD_CRATE))
        crates.add(BreakableCrate(crateId, cid, x, y, z))
    }

    private fun addBarrel(x: Float, y: Float, z: Float) {
        val cid = nextColliderId++
        val barrelId = barrels.size
        val col = floatArrayOf(0.66f, 0.15f, 0.12f)
        spatialGrid.add(WorldAabb(cid, x - 0.55f, y, z - 0.55f, x + 0.55f, y + 1.45f, z + 0.55f, ColliderKind.BARREL, col, entityRefId = barrelId, materialId = MaterialIds.MAT_METAL_BARREL))
        barrels.add(ExplosiveBarrel(barrelId, cid, x, y, z))
    }

    fun rollRarity(highTier: Boolean, rng: Random): Rarity {
        val roll = rng.nextInt(100)
        return if (highTier) {
            when {
                roll < 18 -> Rarity.LEGENDARY
                roll < 44 -> Rarity.EPIC
                roll < 76 -> Rarity.RARE
                else -> Rarity.UNCOMMON
            }
        } else {
            when {
                roll < 5 -> Rarity.LEGENDARY
                roll < 16 -> Rarity.EPIC
                roll < 36 -> Rarity.RARE
                roll < 64 -> Rarity.UNCOMMON
                else -> Rarity.COMMON
            }
        }
    }

    fun spawnRandomLoot(x: Float, y: Float, z: Float, highTier: Boolean, rng: Random) {
        val category = rng.nextInt(100)
        val rarity = rollRarity(highTier, rng)
        val item = when {
            category < 36 -> {
                val wc = WeaponClass.entries[rng.nextInt(WeaponClass.entries.size)]
                WorldLootItem(nextLootId++, x, y, z, LootKind.WEAPON, rarity, weaponClass = wc)
            }
            category < 54 -> {
                val at = AmmoType.entries[rng.nextInt(AmmoType.entries.size)]
                WorldLootItem(nextLootId++, x, y, z, LootKind.AMMO, Rarity.COMMON, ammoType = at, ammoAmount = at.pickupAmount)
            }
            category < 72 -> {
                val c = ConsumableType.entries[rng.nextInt(ConsumableType.entries.size)]
                val r = if (c == ConsumableType.MEDKIT || c == ConsumableType.BIG_SHIELD) Rarity.RARE else Rarity.UNCOMMON
                WorldLootItem(nextLootId++, x, y, z, LootKind.CONSUMABLE, r, consumable = c)
            }
            category < 80 -> {
                val att = AttachmentType.entries[rng.nextInt(AttachmentType.entries.size)]
                WorldLootItem(nextLootId++, x, y, z, LootKind.ATTACHMENT, Rarity.RARE, attachment = att)
            }
            category < 87 -> {
                val g = GrenadeType.entries[rng.nextInt(GrenadeType.entries.size)]
                WorldLootItem(nextLootId++, x, y, z, LootKind.GRENADE, Rarity.UNCOMMON, grenade = g)
            }
            else -> {
                // Boost Armor/Helmet/Backpack spawn rate so visible PUBG tactical gear progression shines!
                val lvl = if (highTier) rng.nextInt(2, 4) else rng.nextInt(1, 4)
                val gearR = when (lvl) { 3 -> Rarity.EPIC; 2 -> Rarity.RARE; else -> Rarity.UNCOMMON }
                val gearKind = when (rng.nextInt(3)) {
                    0 -> LootKind.ARMOR
                    1 -> LootKind.HELMET
                    else -> LootKind.BACKPACK
                }
                WorldLootItem(nextLootId++, x, y, z, gearKind, gearR, gearLevel = lvl)
            }
        }
        lootItems.add(item)
    }

    fun isInsideBush(x: Float, z: Float): Boolean {
        for (i in 0 until bushes.size) {
            val b = bushes[i]
            val dx = x - b.x
            val dz = z - b.z
            if (dx * dx + dz * dz <= b.radius * b.radius) return true
        }
        return false
    }
}
