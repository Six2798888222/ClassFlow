// 课程卡片配色：参考效果图的柔和渐变 + 白色文字
const PALETTE = [
  { main: '#F07FA5', gradient: 'linear-gradient(160deg, #FBA6C4 0%, #F07FA5 100%)' }, // 玫瑰粉
  { main: '#F58D63', gradient: 'linear-gradient(160deg, #FFB392 0%, #F58D63 100%)' }, // 珊瑚橙
  { main: '#5B8FEF', gradient: 'linear-gradient(160deg, #7DB6FF 0%, #5B8FEF 100%)' }, // 天空蓝
  { main: '#3CC9B5', gradient: 'linear-gradient(160deg, #6FE4D2 0%, #3CC9B5 100%)' }, // 薄荷绿
  { main: '#8F80F5', gradient: 'linear-gradient(160deg, #B1A3FF 0%, #8F80F5 100%)' }, // 香芋紫
  { main: '#E7A55F', gradient: 'linear-gradient(160deg, #F7C68C 0%, #E7A55F 100%)' }, // 杏橙
  { main: '#5AA9E8', gradient: 'linear-gradient(160deg, #7EC3F7 0%, #5AA9E8 100%)' }, // 湖蓝
  { main: '#EE709C', gradient: 'linear-gradient(160deg, #F99BBE 0%, #EE709C 100%)' }, // 樱花粉
  { main: '#6A8BF3', gradient: 'linear-gradient(160deg, #8FA9FF 0%, #6A8BF3 100%)' }, // 矢车菊蓝
  { main: '#F2706D', gradient: 'linear-gradient(160deg, #FF9E8C 0%, #F2706D 100%)' } // 珊瑚红
]

export const COURSE_PALETTE = PALETTE

/**
 * 把用户手动选择的颜色（主色 hex）映射回调色板条目；
 * 不在调色板内时按该颜色生成纯色渐变，无法识别时返回 null。
 */
export function paletteColor(main) {
  const text = typeof main === 'string' ? main.trim() : ''
  if (!/^#[0-9a-fA-F]{6}$/.test(text)) return null
  const lower = text.toLowerCase()
  const hit = PALETTE.find((p) => p.main.toLowerCase() === lower)
  if (hit) return hit
  return {
    main: text,
    gradient: `linear-gradient(160deg, ${text} 0%, ${text} 100%)`
  }
}

/**
 * 根据课程名稳定地映射到一个配色，保证同一门课在列表、课表与详情中颜色一致。
 * 返回 { main, gradient }：main 用于小色条 / 标签，gradient 用于课程卡片背景。
 */
export function courseColor(name) {
  const text = String(name || '')
  let hash = 0
  for (let i = 0; i < text.length; i++) {
    hash = (hash * 31 + text.charCodeAt(i)) >>> 0
  }
  return PALETTE[hash % PALETTE.length]
}