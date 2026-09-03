# 菜品素材来源说明

本目录的图片均在项目内本地提供，页面运行时不会访问外部图片地址。原图经居中裁切、
缩放并转换为 960×720 WebP；除另有说明外，裁切后的图片沿用原图许可证。

| 文件 | 对应菜品 | 作者/平台 | 许可证 | 来源 |
| --- | --- | --- | --- | --- |
| default-dish.webp | 默认兜底图 | Change C.C / Pexels | Pexels License | [中式餐桌原图](https://www.pexels.com/photo/assorted-chinese-dishes-on-dining-table-32860303/) |
| kung-pao-chicken.webp | 宫保鸡丁 | Miansari66 / Wikimedia Commons | CC0 1.0 | [原图](https://commons.wikimedia.org/wiki/File:Kung_Pao_Chicken_With_Rice.jpg) |
| fish-flavored-pork.webp | 鱼香肉丝 | Дмитрий Журавлев（dejur）/ Wikimedia Commons | CC BY-SA 3.0 | [原图](https://commons.wikimedia.org/wiki/File:%E9%B1%BC%E9%A6%99%E8%82%89%E4%B8%9D.jpg) |
| tomato-eggs.webp | 番茄炒蛋 | Kaap bij Sneeuw / Wikimedia Commons | CC0 1.0 | [原图](https://commons.wikimedia.org/wiki/File:Tomato_with_egg.jpg) |
| yangzhou-fried-rice.webp | 扬州炒饭 | Andy Li（Onthewings）/ Wikimedia Commons | CC0 1.0 | [原图](https://commons.wikimedia.org/wiki/File:%E6%8F%9A%E5%B7%9E%E7%82%92%E9%A3%AF_-_%E8%86%B3%E5%BF%83%E5%B0%8F%E9%A4%A8.jpg) |
| egg-fried-rice.webp | 蛋炒饭 | You Le / Unsplash | Unsplash License | [原图](https://unsplash.com/photos/fried-rice-with-a-fried-egg-on-top-SxJbKwAa2bk) |
| rice.webp | 米饭 | makafood / Pexels | Pexels License | [原图](https://www.pexels.com/photo/a-white-rice-on-a-stainless-bowl-8956718/) |
| cola.webp | 可乐 | Abdullah Alsaibaie / Pexels | Pexels License | [原图](https://www.pexels.com/photo/cola-with-ice-in-glass-20045266/) |
| sour-plum-drink.webp | 酸梅汤 | 用心阁（Yongxinge）/ Wikimedia Commons | CC BY-SA 3.0 | [原图](https://commons.wikimedia.org/wiki/File:Sour_plum_drink.jpg) |
| disanxian.webp | 地三鲜 | 1700-talet / Wikimedia Commons | CC BY 3.0 | [原图](https://commons.wikimedia.org/wiki/File:Di_san_xian_(home-made).jpg) |

Pexels 素材遵循 [Pexels License](https://www.pexels.com/license/)，Unsplash 素材遵循
[Unsplash License](https://unsplash.com/license)。CC BY/CC BY-SA 图片已在上表提供作者、
原图及许可证信息；本项目对这些图片做了居中裁切、缩放和 WebP 格式转换。

## 替换指引

1. 准备拥有使用权的实拍图，裁切为 4:3、建议 960×720，导出 WebP（单张 ≤200KB）；
2. 用**相同文件名**覆盖本目录对应文件，页面代码无需任何改动；
3. 若新增菜品素材，请同步在 `src/utils/dishImage.js` 的 `BUILT_IN_DISH_IMAGES`
   清单里登记文件名、界面文案和菜名关键词，并更新本表。

油爆双脆、腌笃鲜等尚无准确且许可清晰的本地照片时使用默认兜底图，不使用其他
菜品照片冒充。替换后由集成人员确认图片无水印、无明显误导，再随前端分支提交。
