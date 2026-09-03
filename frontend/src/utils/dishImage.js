// 菜品图片工具（追加开发新增）。
// 素材规范（docs/前端追加开发文档第 12 节）：
//   - 图片统一放在 frontend/public/dishes/，页面只用相对地址 /dishes/xxx.webp；
//   - 不引用网络外链，保证断网答辩可用；
//   - 没有匹配到图片时使用默认图 default-dish.webp。
// 素材来源：Wikimedia Commons、Pexels 与 Unsplash 的许可素材，
// 作者、许可和裁切说明记录在 public/dishes/SOURCES.md。

/** 默认菜品图（与素材规范文件名一致） */
export const DEFAULT_DISH_IMAGE = '/dishes/default-dish.webp'

/**
 * 内置素材清单：文件名与文档第 12 节首批素材一一对应。
 * 菜品管理的“图片选择”下拉框使用这份清单；文件已随项目放入 public/dishes/。
 * keywords 用于“按菜名匹配本地素材”：包含任一关键词即命中该素材。
 */
export const BUILT_IN_DISH_IMAGES = [
  { file: 'default-dish.webp', label: '默认菜品图', keywords: [] },
  { file: 'kung-pao-chicken.webp', label: '宫保鸡丁', keywords: ['宫保', 'kong pao', 'kung pao'] },
  { file: 'fish-flavored-pork.webp', label: '鱼香肉丝', keywords: ['鱼香'] },
  { file: 'tomato-eggs.webp', label: '番茄炒蛋', keywords: ['番茄', '西红柿'] },
  // 蛋炒饭必须放在扬州炒饭之前，并使用明确关键词，避免两者错误共用一张图。
  { file: 'egg-fried-rice.webp', label: '蛋炒饭', keywords: ['蛋炒饭', '蛋炒飯'] },
  { file: 'yangzhou-fried-rice.webp', label: '扬州炒饭', keywords: ['扬州炒饭', '揚州炒飯'] },
  { file: 'disanxian.webp', label: '地三鲜', keywords: ['地三鲜', '地三鮮'] },
  { file: 'rice.webp', label: '米饭', keywords: ['米饭', '白饭', '米饭(小)', '米饭(大)'] },
  { file: 'cola.webp', label: '可乐', keywords: ['可乐', 'cola'] },
  { file: 'sour-plum-drink.webp', label: '酸梅汤', keywords: ['酸梅', '梅汤'] },
]

/**
 * 按菜名在本地素材清单里找图：菜名包含某个素材的任一关键词即命中。
 * 匹配不到返回 null，由调用方继续走默认图。
 * @param {string} [name] 菜品名称（可空）
 * @returns {string|null} /dishes/xxx.webp 或 null
 */
export function matchDishImageByName(name) {
  const text = (name || '').trim().toLowerCase()
  if (!text) return null
  // 跳过 default（keywords 为空），从具体菜品素材里找第一个命中的
  const hit = BUILT_IN_DISH_IMAGES.find(
    (image) => image.keywords.length > 0 && image.keywords.some((keyword) => text.includes(keyword)),
  )
  return hit ? `/dishes/${hit.file}` : null
}

/**
 * 解析菜品展示图片地址，三级优先级：
 *   1. 后端返回的 imageUrl（菜品管理里明确配置过的地址，优先级最高）；
 *   2. 按菜名匹配到的本地素材（ imageUrl 为空时的自动兜底）；
 *   3. 默认图 default-dish.webp。
 * @param {string} [imageUrl] 后端返回的图片地址（可空）
 * @param {string} [name] 菜品名称，用于本地素材匹配（可空）
 * @returns {string} 可用于 <img src> 的相对地址
 */
export function resolveDishImage(imageUrl, name) {
  if (imageUrl && imageUrl.trim()) {
    return imageUrl.trim()
  }
  return matchDishImageByName(name) || DEFAULT_DISH_IMAGE
}
