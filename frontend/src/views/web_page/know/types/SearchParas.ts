//知识封装
export interface SearchParas {
  sortModel?: string;
  pagesize?: number;
  viewModel?: 'DEFAULT' | 'TITLES' | 'GALLERY';
  showSubType?: boolean;
  showTitle?: boolean;
  showDesc?: boolean;
  showMeta?: boolean;
  showTag?: boolean;
  showType?: boolean;
  showImgs?: boolean;
}
