# 电视端扩展

`src/org/tv/douyin/patch` 是生产 Java 代码，`tests` 保留离线转场、画质和原生钩子检查。界面和按键由电视端扩展处理，播放仍走原应用。

从项目根目录按[构建指南](../../docs/构建与验证.md)还原工作树，再运行 `bash work/carplay-tv-hook/build-offline.sh`。原生接线随 [patches/prepared](../../patches/prepared) 管理。

[电视端交互约定](../../docs/电视端交互设计.md) · [本模块的历史开发记录](../../docs/archive/tv6/遥控改造开发记录.md)
