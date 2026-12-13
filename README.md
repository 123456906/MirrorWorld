# MirrorWorld（镜界）

一个使用 Java 编写的大型 Mindustry 内容模组：全新的行星 **Antichthon（反地球）**、完整的「镜潮」建筑体系、单位与自定义科技树，以及重新设计的游戏主界面。支持 **桌面端（Windows / Linux / Mac）与安卓端**。

> 需要 Mindustry **v158 及以上版本**（正式版或 BE 构建）。

## ✨ 内容特性

### 🪐 反地球（Antichthon）
- 自定义行星生成器：绯红菌毯平原、干冰极地、CO₂ 液体海洋、镜面与辉光湖泊、橄榄石沙滩等独特地貌
- 专属矿物：镜棱晶、辉光晶体、虚空矿、深渊矿、锈矿等
- **人造星环**：木星式三层立体环带
  - 行星投下的**背阳阴影**（圆柱投影 + 半影过渡）
  - 放大查看行星（区块显示时）环带自动降低不透明度
- 锁定为永恒黑夜的作战规则，搭配自定义天气与光照

### 🏗 镜潮建筑体系
覆盖核心 / 全息投影 / 防御 / 钻头 / 物流 / 液体 / 电力 / 制造 / 存储 / 效果 / 炮塔 / 单位工厂共 12 大类：
- **全息投影阵列**：在 9×9 网格上手动投影假炮塔与假单位迷惑敌人
- **地形同化装置**：逐步将异星地表转化为己方领地
- **召唤炮塔**：积累伤害后召唤 falcon 护卫
- **可编程前体模块**：绘制专属贴图、自选用途与强度，支持蓝图复制分享
- 更多：碎片地雷、棱镜墙、相位钻头群、迁越核心发射器……

### 🚀 单位与团队
- **航母 ark**：可弹射舰载机的可部署核心舱
- 改装型 Nova / Falcon 等作战单位
- 自定义 **Precursor 前体团队**（专属配色与图标）

### 🖥 界面与体验
- 全新主菜单：星空场景 + 可拖拽自转的行星 + 立体星环
- 自绘菜单按钮，三套布局自适应：
  - **桌面**：logo 下方 4 列网格
  - **手机横屏**：按钮整体左移、下移并放大，贴左侧排列
  - **手机竖屏**：两列贴左下，行自下而上堆叠，不会溢出屏幕
- 玻璃拟态全局主题（面板 / 按钮 / 强调色）
- **抗锯齿开关**：移入「设置 → 图形」（不再占用主菜单角落）
- 自定义加载画面、镜界导览剧情、任务提示

## 📥 安装

1. 从 [Releases](https://github.com/123456906/MirrorWorld/releases) 或 GitHub Actions 构建产物下载 `MirrorWorld.jar`
2. Mindustry 主菜单 → 模组 → 导入 jar 文件（或直接放入 `mods/` 目录）
3. 重启游戏即可

## 🛠 构建

### 桌面测试版
```bash
./gradlew jar
# 产物在 build/libs/MirrorWorldDesktop.jar（仅桌面可用）
```

### 双平台完整版（需要 Android SDK）
```bash
export ANDROID_HOME=<你的 SDK 路径>
./gradlew deploy
# 产物在 build/libs/MirrorWorld.jar（桌面 + 安卓通用）
```

### GitHub Actions 自动构建
仓库已配置 CI：每次 push 自动执行 `gradlew deploy` 并在 Artifacts 上传完整 jar，无需本地环境。

> 注意：对 Mindustry / Arc 的依赖必须声明为 `compileOnly`，不要使用 `implementation`，否则会把整个游戏 API 打进你的 mod jar。

## 💬 社区

欢迎加入 QQ 群反馈问题与交流玩法：**1127248641**（手机端可在游戏主界面点击「加入 QQ 群」按钮一键跳转）

---

*MirrorWorld 基于 [Mindustry Java Mod 模板](https://github.com/Anuken/MindustryJavaModTemplate)搭建，感谢 Anuke 与 Mindustry 社区。*
