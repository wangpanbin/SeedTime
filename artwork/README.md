# 应用图标素材

启动图标由封面图 `../seedtime-cover.jpg` 的视觉语言重新排版而成：暗绿调近黑底 +
细网格、发光的生长绿计时环、环顶嫩芽、环右下角的小机器人。纯图形，不带文字
（48dp 下汉字无法辨认）。

## 资源分层

| 资源 | 用途 | 源文件 |
| --- | --- | --- |
| `mipmap-*/ic_launcher.webp` | Android 8 以下的方形图标 | `cut-sq2.png` |
| `mipmap-*/ic_launcher_round.webp` | Android 8 以下的圆形图标 | `cut-rd3.png` |
| `mipmap-*/ic_launcher_background.png` | 自适应图标背景层（纯网格底纹） | `seedtime-icon-background.jpg` |
| `mipmap-*/ic_launcher_foreground.png` | 自适应图标前景层（主体，透明底） | `cut-fg2.png` |
| `mipmap-*/ic_launcher_monochrome.png` | Android 13+ 主题图标单色层 | `cut-mo7.png` |

`mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 指向这三层。

## 约束

- 前景层画布 108dp，可见遮罩 72dp，安全区直径 66dp；主体按画布 56% 居中摆放
- 背景层必须满幅（108dp 画布铺满），否则自适应图标的视差会露出边缘
- monochrome 层是纯白剪影，着色由系统完成；带黑色残留会让主题图标出现脏块

## 重出流程

1. 改 `prompt-*.txt` 里的提示词，跑 `make_icon_request*.py` 生成请求 JSON
2. `mcode-tools connector call connector__matrix__generate_image --args-file <json>`
3. 主体用 `mcode-tools connector call connector__matrix__remove_image_background` 抠成透明 PNG
4. `python build_icons2.py` 按密度切图并渲染 `preview/` 下的模拟效果

`scratch/` 存放历史轮次的中间产物，可随时删除。