package MirrorWorld.content;

import mindustry.content.TechTree;

import static MirrorWorld.MrCustomTech.customTech;
import static MirrorWorld.content.MirrorSystemPlanets.*;
import static MirrorWorld.content.MrBlocks.*;
import static MirrorWorld.content.MrItems.*;
import static MirrorWorld.content.MrUnits.*;
import static mindustry.type.ItemStack.with;

/**
 * 反地球科技树。
 *
 * 排列参照原版 SerpuloTechTree：根节点下只挂少量分类分支（核心、防御、钻探与流体、物流、
 * 电力、制造、炮塔、地面单位、空中单位、物品图鉴），同类科技再以链式层级向下展开，
 * 避免根节点直接挂几十个子节点导致整棵树横向过宽、初始视野看不到有效内容。
 *
 * 除根核心 core-echo 外，模组方块已取消 alwaysUnlocked，必须通过本科技树解锁；
 * 节点需求统一使用 MrItems 的镜潮材料。
 */
public class MrTechTree {

    private static boolean loaded;

    public static void load() {
        if(loaded) return;
        loaded = true;

        // 反地球行星与根核心默认解锁（与原版 serpulo / erekir 的 alwaysUnlocked = true 一致），
        // 其余模组方块仍需通过科技树逐级解锁
        antichthon.alwaysUnlocked = true;
        coreEcho.alwaysUnlocked = true;

        antichthon.techTree = TechTree.nodeRoot("antichthon", coreEcho, () -> {

            /* ================= 核心与发射 ================= */
            TechTree.node(coreEvoke, with(bauxite, 1500, aluminumPlate, 800, nickelOre, 400), () -> {
                TechTree.node(coreMirror, with(nickelOre, 2500, nickelAlloy, 1200, lithiumBattery, 300), () -> {
                    TechTree.node(coreHalo, with(nickelOre, 4000, nickelAlloy, 2400, lithiumBattery, 800, plutonium, 400), () -> {});
                });
                TechTree.node(coreGlint, with(bauxite, 600, aluminumPlate, 150), () -> {});
                TechTree.node(CoreLauncher.small, with(bauxite, 300, aluminumPlate, 200), () -> {
                    TechTree.node(CoreLauncher.medium, with(aluminumPlate, 700, nickelOre, 500, circuitBoard, 150), () -> {
                        TechTree.node(CoreLauncher.large, with(nickelOre, 1200, nickelAlloy, 800, borosilicateGlass, 400), () -> {
                            TechTree.node(CoreLauncher.finalLauncher, with(molybdenumOre, 1400, plutonium, 500, tungstenAlloy, 800), () -> {});
                        });
                    });
                });
                TechTree.node(assimilator, with(aluminumPlate, 800, nickelOre, 600, circuitBoard, 200), () -> {
                    TechTree.node(summonTurret, with(bauxite, 600, aluminumPlate, 400, nickelOre, 300), () -> {});
                    TechTree.node(customTech, with(opticalLens, 200, circuitBoard, 150), () -> {});
                    TechTree.node(veilNode, with(carbonFiber, 150), () -> {});
                    TechTree.node(haloProjector, with(opticalLens, 250), () -> {});
                    TechTree.node(hologramArray, with(opticalLens, 250, circuitBoard, 200, borosilicateGlass, 150), () -> {});
                    TechTree.node(auroraDome, with(borosilicateGlass, 300, circuitBoard, 200), () -> {});
                    TechTree.node(mirrorShield, with(nickelAlloy, 400, carbonFiber, 200), () -> {});
                    TechTree.node(terraformer, with(aluminumPlate, 200, nickelOre, 150), () -> {});
                });
            });

            /* ================= 防御 ================= */
            TechTree.node(shardWall, with(bauxite, 60), () -> {
                TechTree.node(shardWallLarge, with(bauxite, 300), () -> {});
                TechTree.node(shardDoor, with(bauxite, 150), () -> {});

                TechTree.node(facetWall, with(aluminumPlate, 100), () -> {
                    TechTree.node(facetWallLarge, with(aluminumPlate, 500), () -> {});
                    TechTree.node(facetDoor, with(aluminumPlate, 250), () -> {});
                    TechTree.node(mirrorWall, with(nickelAlloy, 150), () -> {});

                    TechTree.node(prismWall, with(nickelOre, 200), () -> {
                        TechTree.node(prismWallLarge, with(nickelOre, 900), () -> {});
                    });

                    TechTree.node(veilWall, with(carbonFiber, 250), () -> {
                        TechTree.node(veilWallLarge, with(carbonFiber, 1000), () -> {});
                    });
                });
            });

            /* ================= 钻探与流体 ================= */
            TechTree.node(echoDrill, with(bauxite, 100, aluminumPlate, 80), () -> {
                TechTree.node(prismDrill, with(nickelOre, 150), () -> {
                    TechTree.node(lumenDrill, with(tungstenOre, 250), () -> {});
                });
                TechTree.node(mirrorBore, with(nickelAlloy, 300), () -> {});
                TechTree.node(abyssBore, with(molybdenumOre, 400, tungstenAlloy, 200), () -> {});
                TechTree.node(shardMine, with(bauxite, 100, nickelOre, 80), () -> {});

                TechTree.node(tideConduit, with(aluminumPlate, 50), () -> {
                    TechTree.node(prismConduit, with(nickelOre, 80), () -> {});
                    TechTree.node(echoBridge, with(circuitBoard, 120, aluminumPlate, 80), () -> {
                        TechTree.node(mirrorBridge, with(nickelAlloy, 150, circuitBoard, 80), () -> {});
                        TechTree.node(tideBridge, with(nickelAlloy, 100, opticalLens, 40), () -> {});
                    });
                    TechTree.node(echoPump, with(aluminumPlate, 80, circuitBoard, 40), () -> {});
                    TechTree.node(abyssPump, with(molybdenumOre, 200, tungstenAlloy, 100), () -> {});
                });
            });

            /* ================= 物流与存储 ================= */
            TechTree.node(mirageConveyor, with(bauxite, 30), () -> {
                TechTree.node(prismConveyor, with(nickelOre, 60), () -> {});
                TechTree.node(shardStack, with(bauxite, 30, aluminumPlate, 15), () -> {});
                TechTree.node(shardJunction, with(bauxite, 40), () -> {});
                TechTree.node(facetRouter, with(aluminumPlate, 60), () -> {});
                TechTree.node(facetSorter, with(circuitBoard, 80), () -> {});
                TechTree.node(echoContainer, with(bauxite, 200), () -> {
                    TechTree.node(mirrorVault, with(nickelAlloy, 400), () -> {
                        TechTree.node(abyssVault, with(plutonium, 200, tungstenAlloy, 300), () -> {});
                    });
                });
            });

            /* ================= 电力 ================= */
            TechTree.node(lumenNode, with(bauxite, 100, aluminumPlate, 80), () -> {
                TechTree.node(lumenTower, with(tungstenOre, 200), () -> {});
                TechTree.node(shardBattery, with(bauxite, 150), () -> {});
                TechTree.node(prismBattery, with(nickelOre, 250), () -> {});
                TechTree.node(glowPanel, with(tungstenOre, 200), () -> {});
                TechTree.node(auroraPanel, with(opticalLens, 200), () -> {});

                TechTree.node(emberVent, with(aluminumPlate, 200), () -> {
                    TechTree.node(emberGenerator, with(nickelAlloy, 300), () -> {});
                });

                TechTree.node(voidReactor, with(molybdenumOre, 600, tungstenAlloy, 400, lithiumBattery, 200), () -> {
                    TechTree.node(FusionCore.blueprint, with(tungstenAlloy, 400, borosilicateGlass, 300, circuitBoard, 250), () -> {
                        TechTree.node(FusionCore.core, with(molybdenumOre, 800, tungstenAlloy, 600, lithiumBattery, 400, circuitBoard, 500), () -> {
                            TechTree.node(FusionCore.pipe, with(tungstenAlloy, 200, borosilicateGlass, 120, lithiumBattery, 80, circuitBoard, 100), () -> {});
                        });
                    });
                });
            });

            /* ================= 制造 ================= */
            TechTree.node(shardKiln, with(bauxite, 120), () -> {
                TechTree.node(rustSmelter, with(limoniteOre, 60, bauxite, 40), () -> {
                    TechTree.node(duneForge, with(carbonSteel, 90, aluminumPlate, 60), () -> {});
                });
                TechTree.node(facetPress, with(bauxite, 200), () -> {
                    TechTree.node(prismSmelter, with(nickelOre, 300), () -> {});
                    TechTree.node(crystalCrucible, with(nickelOre, 500, aluminumPlate, 300), () -> {});
                    TechTree.node(mirrorFoundry, with(tungstenOre, 400, nickelOre, 300), () -> {});
                    TechTree.node(pyraMixer, with(opticalLens, 300), () -> {});
                    TechTree.node(cryoMixer, with(tungstenOre, 300), () -> {});
                    TechTree.node(facetMixer, with(nickelOre, 500, tungstenOre, 400, aluminumPlate, 300), () -> {});
                    TechTree.node(facetSeparator, with(circuitBoard, 300, nickelAlloy, 200), () -> {});
                    TechTree.node(echoFabricator, with(circuitBoard, 400, nickelAlloy, 300, borosilicateGlass, 200), () -> {});

                    TechTree.node(alloyForge, with(aluminumPlate, 800, nickelOre, 600, tungstenOre, 400, borosilicateGlass, 200), () -> {
                        TechTree.node(veilWeaver, with(nickelAlloy, 500, tungstenOre, 400, borosilicateGlass, 300, opticalLens, 200), () -> {});
                    });
                });
                TechTree.node(mirrorStill, with(aluminumPlate, 300, circuitBoard, 100), () -> {});
                TechTree.node(lumenLeach, with(tungstenOre, 300), () -> {});
                TechTree.node(voidRefinery, with(molybdenumOre, 300, nickelAlloy, 200), () -> {});
                TechTree.node(mirrorMelter, with(nickelAlloy, 300), () -> {});
                TechTree.node(phaseDissolver, with(borosilicateGlass, 300, circuitBoard, 150), () -> {});
                TechTree.node(echoReactor, with(lithiumBattery, 300, tungstenAlloy, 200), () -> {});
            });

            /* ================= 炮塔 ================= */
            TechTree.node(glintTurret, with(bauxite, 200), () -> {
                TechTree.node(shardScatter, with(nickelOre, 250), () -> {
                    TechTree.node(mirrorShotgun, with(nickelOre, 300, aluminumPlate, 200), () -> {});
                    TechTree.node(prismMortar, with(nickelOre, 400, nickelAlloy, 200), () -> {
                        TechTree.node(voidPulsar, with(molybdenumOre, 900, tungstenAlloy, 500), () -> {});
                    });
                });
                TechTree.node(facetLancer, with(nickelOre, 300, nickelAlloy, 100), () -> {
                    TechTree.node(mirageArc, with(nickelAlloy, 300, circuitBoard, 100), () -> {
                        TechTree.node(echoRipple, with(circuitBoard, 250, opticalLens, 100), () -> {
                            TechTree.node(prismCyclone, with(opticalLens, 300, borosilicateGlass, 150), () -> {});
                        });
                    });
                });
                TechTree.node(abyssLance, with(molybdenumOre, 500, tungstenAlloy, 200), () -> {
                    TechTree.node(haloBeam, with(opticalLens, 400, circuitBoard, 300, tungstenAlloy, 250), () -> {
                        TechTree.node(auroraRail, with(opticalLens, 600, circuitBoard, 500, plutonium, 300), () -> {});
                    });
                });
                TechTree.node(veilSegment, with(carbonFiber, 200, nickelAlloy, 150), () -> {
                    TechTree.node(prismRepair, with(nickelOre, 200, borosilicateGlass, 100), () -> {});
                });
            });

            /* ================= 地面单位 ================= */
            TechTree.node(shardAssembler, with(bauxite, 150, aluminumPlate, 200), () -> {
                TechTree.node(mite, with(aluminumPlate, 30), () -> {});
                TechTree.node(rusthound, with(limoniteOre, 40, aluminumPlate, 30), () -> {});
                TechTree.node(crawler, with(bauxite, 40, nickelOre, 30), () -> {});
                TechTree.node(dagger, with(nickelOre, 50, aluminumPlate, 30), () -> {});
                TechTree.node(duneWalker, with(carbonSteel, 80, armorPlate, 40), () -> {});

                TechTree.node(facetUpgrader, with(nickelOre, 400, opticalLens, 200), () -> {
                    TechTree.node(nomad, with(nickelOre, 80, nickelAlloy, 40), () -> {});
                    TechTree.node(sabre, with(nickelOre, 100, nickelAlloy, 60), () -> {});
                    TechTree.node(mace, with(nickelOre, 120, nickelAlloy, 80), () -> {});

                    TechTree.node(prismUpgrader, with(nickelAlloy, 600, tungstenOre, 400), () -> {
                        TechTree.node(mender, with(borosilicateGlass, 100, opticalLens, 80), () -> {});
                        TechTree.node(buster, with(borosilicateGlass, 150, nickelAlloy, 100), () -> {});
                        TechTree.node(aegis, with(borosilicateGlass, 200, lithiumBattery, 80), () -> {});

                        TechTree.node(abyssReconstructor, with(plutonium, 400, tungstenAlloy, 600, circuitBoard, 500), () -> {
                            TechTree.node(leviathan, with(plutonium, 150, tungstenAlloy, 200), () -> {});
                            TechTree.node(ark, with(plutonium, 250, tungstenAlloy, 300), () -> {});
                            TechTree.node(skylift, with(plutonium, 200, carbonFiber, 200), () -> {});
                        });
                    });
                });

                TechTree.node(abyssFoundry, with(molybdenumOre, 700, carbonFiber, 400, plutonium, 300), () -> {});
            });

            /* ================= 空中单位 ================= */
            TechTree.node(skyForge, with(nickelOre, 300, nickelAlloy, 200), () -> {
                TechTree.node(vulture, with(nickelOre, 80), () -> {});
                TechTree.node(cinderfly, with(limoniteOre, 50, nickelOre, 60), () -> {});
                TechTree.node(wyvern, with(nickelOre, 150, nickelAlloy, 80), () -> {});
                TechTree.node(specter, with(nickelOre, 250, nickelAlloy, 150), () -> {});
                TechTree.node(falcon, with(nickelOre, 200, nickelAlloy, 100), () -> {});
                TechTree.node(nova, with(bauxite, 200, aluminumPlate, 100), () -> {});
                TechTree.node(envoy, with(nickelOre, 180, circuitBoard, 100), () -> {});
                TechTree.node(cargo, with(aluminumPlate, 150, circuitBoard, 80), () -> {});
            });

            /* ================= 物品图鉴 ================= */
            TechTree.nodeProduce(bauxite, () -> {
                TechTree.nodeProduce(aluminumPlate, () -> {});

                TechTree.nodeProduce(nickelOre, () -> {
                    TechTree.nodeProduce(tungstenOre, () -> {});
                    TechTree.nodeProduce(opticalLens, () -> {});
                    TechTree.nodeProduce(borosilicateGlass, () -> {});
                    TechTree.nodeProduce(circuitBoard, () -> {});
                });

                TechTree.nodeProduce(molybdenumOre, () -> {
                    TechTree.nodeProduce(uraniumOre, () -> {});
                    TechTree.nodeProduce(nickelAlloy, () -> {});
                    TechTree.nodeProduce(opticFiber, () -> {});
                    TechTree.nodeProduce(carbonFiber, () -> {});
                    TechTree.nodeProduce(lithiumBattery, () -> {});
                    TechTree.nodeProduce(tungstenAlloy, () -> {});
                    TechTree.nodeProduce(plutonium, () -> {});
                });

                TechTree.nodeProduce(limoniteOre, () -> {
                    TechTree.nodeProduce(carbonSteel, () -> {
                        TechTree.nodeProduce(armorPlate, () -> {});
                    });
                });
            });
        });
    }
}
