package MirrorWorld.content;

import arc.graphics.Color;
import mindustry.content.StatusEffects;
import mindustry.type.Item;
import mindustry.type.Liquid;

/**
 * 镜潮（Mirror Tide）物品与流体表。
 *
 * 题材：金属、合金与非晶材料。命名沿用原版 kebab-case 规则。
 *
 * 原矿（5）  bauxite / nickel-ore / tungsten-ore / molybdenum-ore / uranium-ore
 * 加工（10） aluminum-plate / nickel-alloy / optic-fiber / optical-lens / circuit-board
 *            borosilicate-glass / carbon-fiber / lithium-battery / tungsten-alloy / plutonium
 * 流体（7）  mirror-fluid / lumen-solution / cryo-prism / void-essence
 *            molten-mirror / echo-plasma / phase-solvent
 *
 * 说明：本表只定义内容。MrBlocks 已把这些物品/流体接入建造需求、炮塔弹药、
 * 工厂配方与单位工厂计划；MrItems.load() 带幂等保护，MrBlocks.load() 会自动调用。
 * 缺少贴图时游戏会使用占位图标，流体缺少贴图时同样会显示占位。
 */
public class MrItems {

    /* ================= 原矿 ================= */
    public static Item bauxite, nickelOre, tungstenOre, molybdenumOre, uraniumOre;

    /* ================= 废土金属 ================= */
    public static Item limoniteOre, carbonSteel, armorPlate;

    /* ================= 加工材料 ================= */
    public static Item aluminumPlate, nickelAlloy, opticFiber, opticalLens, circuitBoard,
            borosilicateGlass, carbonFiber, lithiumBattery, tungstenAlloy, plutonium;

    /* ================= 流体 ================= */
    public static Liquid mirrorFluid, lumenSolution, cryoPrism, voidEssence,
            moltenMirror, echoPlasma, phaseSolvent;

    private static boolean loaded;

    public static void load() {
        if (loaded) return;
        loaded = true;

        /* ============================================================
         *  原矿
         * ============================================================ */

        // 铝土矿：最常见的铝系原矿，硬度很低，用基础钻头即可开采。
        bauxite = new Item("bauxite", Color.valueOf("cdeeff")) {{
            hardness = 1;
            cost = 0.7f;
            healthScaling = 0.1f;
            flammability = 0f;
        }};

        // 镍矿：带轻微电荷的硫化镍矿石，需要镍矿钻头。
        nickelOre = new Item("nickel-ore", Color.valueOf("b39dff")) {{
            hardness = 2;
            cost = 1.0f;
            charge = 0.1f;
            healthScaling = 0.3f;
        }};

        // 钨矿：高熔点钨矿石，硬度较高，需要钨矿钻头。
        tungstenOre = new Item("tungsten-ore", Color.valueOf("f4ffb0")) {{
            hardness = 3;
            cost = 1.4f;
            charge = 0.25f;
            healthScaling = 0.4f;
        }};

        // 钼矿：深色高密度矿石，带弱放射性，需要深层钻头。
        molybdenumOre = new Item("molybdenum-ore", Color.valueOf("6a4a8a")) {{
            hardness = 4;
            cost = 2.0f;
            radioactivity = 0.4f;
            explosiveness = 0.1f;
            healthScaling = 0.6f;
        }};

        // 铀矿：矿脉最深处的放射性矿石，需要终局钻头。
        uraniumOre = new Item("uranium-ore", Color.valueOf("4a2a5a")) {{
            hardness = 5;
            cost = 3.0f;
            radioactivity = 0.8f;
            explosiveness = 0.2f;
            healthScaling = 1.0f;
        }};

        /* ============================================================
         *  废土金属
         * ============================================================ */

        // 褐铁矿：废弃氧化铁矿石，粗糙易采，金属链的起点。
        limoniteOre = new Item("limonite-ore", Color.valueOf("c0783c")) {{
            hardness = 2;
            cost = 0.8f;
            healthScaling = 0.3f;
        }};

        // 碳钢：粗铸高碳钢材，坚固耐用，装甲与重型结构的主料。
        carbonSteel = new Item("carbon-steel", Color.valueOf("8a9098")) {{
            cost = 1.0f;
            healthScaling = 1.3f;
        }};

        // 装甲钢板：经防锈处理的重型钢板，单位与大型炮塔的装甲。
        armorPlate = new Item("armor-plate", Color.valueOf("b09060")) {{
            cost = 1.6f;
            healthScaling = 1.6f;
        }};

        /* ============================================================
         *  加工材料
         * ============================================================ */

        // 铝板：最基础的板材，替代铜/铅板在镜潮建筑中的位置。
        aluminumPlate = new Item("aluminum-plate", Color.valueOf("9db9c9")) {{
            cost = 0.6f;
            healthScaling = 0.5f;
        }};

        // 镍合金：中期的通用结构材料，轻且韧。
        nickelAlloy = new Item("nickel-alloy", Color.valueOf("8fd8e8")) {{
            cost = 1.3f;
            healthScaling = 1.2f;
        }};

        // 光纤：导光又导电的玻璃纤维细丝，用于电子与炮塔。
        opticFiber = new Item("optic-fiber", Color.valueOf("d8ffb0")) {{
            cost = 1.1f;
            charge = 0.4f;
            healthScaling = 0.8f;
        }};

        // 光学透镜：聚焦光束的玻璃透镜，激光炮塔的核心部件。
        opticalLens = new Item("optical-lens", Color.valueOf("a8d8ff")) {{
            cost = 1.2f;
            charge = 0.2f;
            healthScaling = 1.0f;
        }};

        // 电路板：记录与重放电信号的电子基板，用于高级瞄准与召唤设备。
        circuitBoard = new Item("circuit-board", Color.valueOf("e0c8ff")) {{
            cost = 1.5f;
            charge = 0.6f;
            flammability = 0.05f;
            healthScaling = 1.2f;
        }};

        // 硼硅玻璃：耐高温的半透明玻璃，可吸收激光。
        borosilicateGlass = new Item("borosilicate-glass", Color.valueOf("7fe8d8")) {{
            cost = 1.4f;
            healthScaling = 1.4f;
        }};

        // 碳纤维：高强度碳纤维，用于护盾与维修设备。
        carbonFiber = new Item("carbon-fiber", Color.valueOf("c8b0e8")) {{
            cost = 1.8f;
            flammability = 0.1f;
            healthScaling = 1.6f;
        }};

        // 锂电池：把电力储存进电芯的储能单元。
        lithiumBattery = new Item("lithium-battery", Color.valueOf("ff9de0")) {{
            cost = 2.2f;
            charge = 1.0f;
            explosiveness = 0.3f;
            healthScaling = 1.8f;
        }};

        // 钨合金：后期主力合金，兼顾强度与耐热。
        tungstenAlloy = new Item("tungsten-alloy", Color.valueOf("ffd8a0")) {{
            cost = 2.8f;
            charge = 1.4f;
            healthScaling = 2.2f;
        }};

        // 钚：镜潮科技的终点材料，带强放射性与不稳定性。
        plutonium = new Item("plutonium", Color.valueOf("4a2a6a")) {{
            cost = 4.0f;
            radioactivity = 1.2f;
            explosiveness = 0.6f;
            healthScaling = 3.0f;
        }};

        /* ============================================================
         *  流体
         * ============================================================ */

        // 镜液：清澈的浅蓝冷却液，性质接近水但导热更好。
        mirrorFluid = new Liquid("mirror-fluid", Color.valueOf("9fd8ff")) {{
            heatCapacity = 0.65f;
            viscosity = 0.35f;
            temperature = 0.42f;
            coolant = true;
            lightColor = Color.valueOf("9fd8ff").a(0.25f);
        }};

        // 流明溶液：带荧光的浅绿液体，可作冷却液，也可参与发光材料合成。
        lumenSolution = new Liquid("lumen-solution", Color.valueOf("d8ff9f")) {{
            heatCapacity = 0.55f;
            viscosity = 0.4f;
            temperature = 0.5f;
            flammability = 0.15f;
            coolant = true;
            lightColor = Color.valueOf("e8ffb0").a(0.35f);
        }};

        // 霜棱液：极低温冷却液，替代原版冷冻液。
        cryoPrism = new Liquid("cryo-prism", Color.valueOf("b8f4ff")) {{
            heatCapacity = 0.95f;
            viscosity = 0.35f;
            temperature = 0.08f;
            coolant = true;
            lightColor = Color.valueOf("b8f4ff").a(0.3f);
        }};

        // 虚空精粹：深紫色的高能液体，不稳定且易燃易爆。
        voidEssence = new Liquid("void-essence", Color.valueOf("6a3a9a")) {{
            heatCapacity = 0.7f;
            viscosity = 0.6f;
            temperature = 0.35f;
            explosiveness = 0.45f;
            coolant = true;
            blockReactive = false;
            lightColor = Color.valueOf("9a5ad8").a(0.3f);
            effect = StatusEffects.none;
        }};

        // 熔镜：熔融态的镜质材料，温度极高，不能作为冷却液。
        moltenMirror = new Liquid("molten-mirror", Color.valueOf("ffb066")) {{
            heatCapacity = 0.45f;
            viscosity = 0.75f;
            temperature = 1f;
            flammability = 0.2f;
            explosiveness = 0.1f;
            coolant = false;
            lightColor = Color.valueOf("ffb066").a(0.4f);
            effect = StatusEffects.melting;
        }};

        // 回声等离子：气态流体，不形成液洼，用于终局反应堆与相位设备。
        echoPlasma = new Liquid("echo-plasma", Color.valueOf("e0d0ff")) {{
            gas = true;
            gasColor = Color.valueOf("e8e0ff");
            heatCapacity = 0.3f;
            viscosity = 0.1f;
            temperature = 0.9f;
            explosiveness = 0.25f;
            coolant = false;
            lightColor = Color.valueOf("e0d0ff").a(0.45f);
            effect = StatusEffects.shocked;
        }};

        // 相位溶剂：溶解相位纤维的淡蓝溶剂，可冷却，不与方块反应。
        phaseSolvent = new Liquid("phase-solvent", Color.valueOf("8fa8ff")) {{
            heatCapacity = 0.6f;
            viscosity = 0.3f;
            temperature = 0.3f;
            flammability = 0.05f;
            coolant = true;
            blockReactive = false;
            lightColor = Color.valueOf("8fa8ff").a(0.25f);
        }};
    }
}
