export interface Menu {
  id: string;
  name: string;
  sortcode: number;
  menukey: string;
  children: Menu[];
  /**一级菜单配置的 EP 图标组件名（仅一级可能有值）；空/非法时左栏显示默认 Menu */
  icon?: string | null;
}
