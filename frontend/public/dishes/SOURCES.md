# 菜品素材来源说明

本目录下的 WebP 图片是**设计生成的演示占位素材**（SVG 排版渲染，非实拍照片）。
制作原因：项目约定不引用网络外链、不使用来源不明图片，而准备期内没有可用的
实拍素材，AI 文生图服务在当前环境不可用（始终返回占位图）。

| 文件 | 对应菜品 | 生成方式 |
| --- | --- | --- |
| default-dish.webp | 默认兜底图 | SVG 排版渲染 → sharp 转 WebP（640×480） |
| kung-pao-chicken.webp | 宫保鸡丁 | 同上 |
| fish-flavored-pork.webp | 鱼香肉丝 | 同上 |
| tomato-eggs.webp | 番茄炒蛋 | 同上 |
| yangzhou-fried-rice.webp | 扬州炒饭 | 同上 |
| rice.webp | 米饭 | 同上 |
| cola.webp | 可乐 | 同上 |
| sour-plum-drink.webp | 酸梅汤 | 同上 |

## 替换指引

1. 准备好实拍图（或 AI 生成图），裁切为 4:3、建议 640×480，导出 WebP（单张 ≤200KB）；
2. 用**相同文件名**覆盖本目录对应文件，页面代码无需任何改动；
3. 若新增菜品素材，请同步在 `src/utils/dishImage.js` 的 `BUILT_IN_DISH_IMAGES`
   清单里登记文件名、界面文案和菜名关键词，并更新本表。

替换后由集成人员确认图片无水印、无明显误导，再随前端分支提交。
