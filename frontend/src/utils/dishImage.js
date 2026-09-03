// 菜品图片工具（追加开发新增）。
// 素材规范（docs/前端追加开发文档第 12 节）：
//   - 图片统一放在 frontend/public/dishes/，页面只用相对地址 /dishes/xxx.webp；
//   - 不引用网络外链，保证断网答辩可用；
//   - 没有选择图片时使用默认图 default-dish.webp。
// 素材文件由集成人员确认后放入 public/dishes/；文件尚未放入时页面组件
// 会捕获加载失败并显示占位区域，绝不出现破图标志。

/** 默认菜品图（与素材规范文件名一致） */
export const DEFAULT_DISH_IMAGE = '/dishes/default-dish.webp'

/**
 * 内置素材清单：文件名与文档第 12 节首批素材一一对应。
 * 菜品管理的“图片选择”下拉框使用这份清单；文件是否已放入 public/dishes/
 * 由集成人员保证，页面只用文件名拼地址。
 */
export const BUILT_IN_DISH_IMAGES = [
  { file: 'default-dish.webp', label: '默认菜品图' },
  { file: 'kung-pao-chicken.webp', label: '宫保鸡丁' },
  { file: 'fish-flavored-pork.webp', label: '鱼香肉丝' },
  { file: 'tomato-eggs.webp', label: '番茄炒蛋' },
  { file: 'yangzhou-fried-rice.webp', label: '扬州炒饭' },
  { file: 'rice.webp', label: '米饭' },
  { file: 'cola.webp', label: '可乐' },
  { file: 'sour-plum-drink.webp', label: '酸梅汤' },
]

/**
 * 解析菜品展示图片地址。
 * @param {string} [imageUrl] 后端返回的图片地址（可空）
 * @returns {string} 可用于 <img src> 的相对地址；空值回退默认图
 */
export function resolveDishImage(imageUrl) {
  if (imageUrl && imageUrl.trim()) {
    return imageUrl.trim()
  }
  return DEFAULT_DISH_IMAGE
}
