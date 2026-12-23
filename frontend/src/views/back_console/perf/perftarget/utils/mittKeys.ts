/**目标管理页私有 mitt 事件枚举*/
export default {
  /**目标保存成功（创建/编辑）：载荷 { mode: 'create'|'edit', parentid: string } */
  target_saved: 'perf_target_saved',
  /**对齐关系变更（新增/删除，横向双向由后端联动）：目标地图需重载关系线 */
  talign_changed: 'perf_talign_changed',
};
