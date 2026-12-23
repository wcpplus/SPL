/**
 * 标签分级（标签类别 taglevel）展示工具
 * 分级优先级：领域 > 实体 > 场景 > 管理
 */
export type TagLevelType = 'primary' | 'success' | 'warning' | 'danger' | 'info';

//标签分级中文显示
export const tagLevelLabel = (level?: string): string => {
  const map: Record<string, string> = { DOMAIN: '领域', ENTITY: '实体', SCENE: '场景', MANAGE: '管理' };
  return (level && map[level]) || level || '';
};

//标签分级颜色映射（用于 el-tag 的 type）
const tagLevelTypeMap: Record<string, TagLevelType> = {
  DOMAIN: 'primary', // 领域-蓝
  ENTITY: 'success', // 实体-绿
  SCENE: 'warning',  // 场景-橙
  MANAGE: 'info',    // 管理-灰
};
export const tagLevelType = (level: string): TagLevelType => tagLevelTypeMap[level] || 'info';

//供筛选器循环渲染的分级列表
export const tagLevels: Array<{ key: string; label: string; type: TagLevelType }> = [
  { key: 'DOMAIN', label: '领域', type: 'primary' },
  { key: 'ENTITY', label: '实体', type: 'success' },
  { key: 'SCENE', label: '场景', type: 'warning' },
  { key: 'MANAGE', label: '管理', type: 'info' },
];
