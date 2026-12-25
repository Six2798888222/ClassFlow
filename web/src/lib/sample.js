const range = (a, b) => Array.from({ length: b - a + 1 }, (_, i) => a + i)

/**
 * 示例课表，用于在没有连接教务系统时预览首页效果。
 */
export function createSampleCourses() {
  return [
    { id: 'demo-1', name: '高等数学 A', teacher: '张伟', room: '教一 101', day: 1, start: 1, end: 2, weeks: range(1, 20) },
    { id: 'demo-2', name: '大学英语', teacher: '李静', room: '外语楼 203', day: 1, start: 3, end: 4, weeks: range(1, 18) },
    { id: 'demo-3', name: '数据结构', teacher: '王磊', room: '实验楼 305', day: 2, start: 1, end: 2, weeks: range(1, 20) },
    { id: 'demo-4', name: '大学物理', teacher: '陈刚', room: '理科楼 102', day: 2, start: 5, end: 6, weeks: range(1, 20) },
    { id: 'demo-5', name: '线性代数', teacher: '刘洋', room: '教学楼 2-201', day: 3, start: 3, end: 4, weeks: range(1, 20) },
    {
      id: 'demo-6',
      name: '数据结构实验',
      teacher: '王磊',
      room: '机房 A402',
      day: 3,
      start: 7,
      end: 8,
      weeks: range(3, 19).filter((w) => w % 2 === 1)
    },
    { id: 'demo-7', name: '体育（篮球）', teacher: '赵强', room: '东区篮球场', day: 4, start: 5, end: 6, weeks: range(1, 20) },
    { id: 'demo-8', name: '毛概', teacher: '孙丽', room: '教学楼 1-302', day: 5, start: 1, end: 2, weeks: range(1, 19) },
    { id: 'demo-9', name: '操作系统', teacher: '周涛', room: '实验楼 208', day: 5, start: 5, end: 6, weeks: range(1, 20) }
  ]
}