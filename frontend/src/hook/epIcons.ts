/**
 * Element Plus 图标同源清单：图标选择器与各渲染方（流程卡、左栏菜单）共用，
 * 保证「可选即可渲染」。main.ts 已将全部图标全局注册，<component :is="name"/> 可直接用字符串名。
 */
import * as ElIcons from '@element-plus/icons-vue';

/** 全部 EP 图标组件名（PascalCase） */
export const EP_ICON_NAMES: string[] = Object.keys(ElIcons).filter(
  name => /^[A-Za-z][A-Za-z0-9]*$/.test(name),
);

const EP_ICON_NAME_SET = new Set(EP_ICON_NAMES);

/** 名称是否为已注册的 EP 图标组件（空值/非法名返回 false，渲染方据此回退默认图标） */
export const isEpIcon = (name?: string | null): name is string =>
  !!name && EP_ICON_NAME_SET.has(name);

/** 图标分组（图标选择器无分页、按组浏览）；每组内部仅放真实导出的名字 */
export interface EpIconGroup {
  key: string;
  label: string;
  icons: string[];
}

/**
 * 常用导航/业务图标（选择器置顶组）。
 * 运行时再按实际导出版本过滤一次，清单写错的名字静默丢弃，不影响组件工作。
 */
const FAVORITE_CANDIDATES = [
  'Menu', 'Setting', 'User', 'UserFilled', 'Document', 'Tickets', 'List',
  'DataAnalysis', 'Files', 'Folder', 'FolderOpened', 'Notebook', 'Calendar', 'Money', 'Wallet',
  'ShoppingCart', 'Stamp', 'Promotion', 'Bell', 'Message', 'ChatDotRound', 'HomeFilled',
  'OfficeBuilding', 'Monitor', 'Connection', 'Tools', 'Box', 'Goods', 'Operation', 'Grid',
  'Histogram',
];

/** 业务分组（「常用」组成员会从这里自动去重，每个图标全库只出现一次） */
const RAW_GROUPS: EpIconGroup[] = [
  {
    key: 'nav', label: '导航菜单', icons: [
      'Management', 'Guide', 'House', 'School', 'Shop', 'SetUp',
    ],
  },
  {
    key: 'user', label: '人员沟通', icons: [
      'Avatar', 'Female', 'Male', 'Headset', 'Service', 'Phone', 'PhoneFilled', 'Comment',
      'ChatDotSquare', 'ChatLineRound', 'ChatLineSquare', 'ChatRound', 'ChatSquare',
      'MessageBox', 'BellFilled', 'Mute', 'MuteNotification', 'Notification',
    ],
  },
  {
    key: 'doc', label: '文档编辑', icons: [
      'DocumentAdd', 'DocumentChecked', 'DocumentCopy', 'DocumentDelete', 'DocumentRemove',
      'FolderAdd', 'FolderChecked', 'FolderDelete', 'FolderRemove', 'Memo', 'Ticket',
      'Reading', 'ReadingLamp', 'Edit', 'EditPen', 'Brush', 'BrushFilled', 'Scissor',
      'Printer', 'CopyDocument', 'Paperclip', 'Postcard',
    ],
  },
  {
    key: 'biz', label: '财务业务', icons: [
      'WalletFilled', 'Coin', 'CreditCard', 'GoldMedal', 'Medal', 'Trophy', 'TrophyBase',
      'Present', 'Discount', 'PriceTag', 'Sell', 'SoldOut', 'GoodsFilled', 'ShoppingCartFull',
      'ShoppingBag', 'ShoppingTrolley', 'Handbag', 'Briefcase', 'Suitcase', 'SuitcaseLine',
      'Opportunity',
    ],
  },
  {
    key: 'chart', label: '数据图表', icons: [
      'DataBoard', 'DataLine', 'TrendCharts', 'PieChart', 'Odometer', 'Rank',
    ],
  },
  {
    key: 'media', label: '媒体设备', icons: [
      'Camera', 'CameraFilled', 'VideoCamera', 'VideoCameraFilled', 'VideoPause', 'VideoPlay',
      'Film', 'Picture', 'PictureFilled', 'PictureRounded', 'Iphone', 'Cellphone',
      'Microphone', 'Mic', 'Mouse', 'ChromeFilled', 'Crop', 'ScaleToOriginal',
    ],
  },
  {
    key: 'place', label: '位置天气', icons: [
      'Location', 'LocationFilled', 'LocationInformation', 'AddLocation', 'DeleteLocation',
      'MapLocation', 'Coordinate', 'Compass', 'Place', 'Position', 'Sunny', 'Sunrise',
      'Sunset', 'Moon', 'MoonNight', 'Cloudy', 'MostlyCloudy', 'PartlyCloudy', 'Drizzling',
      'Pouring', 'Umbrella', 'WindPower',
    ],
  },
  {
    key: 'action', label: '箭头与操作', icons: [
      'ArrowDown', 'ArrowDownBold', 'ArrowLeft', 'ArrowLeftBold', 'ArrowRight',
      'ArrowRightBold', 'ArrowUp', 'ArrowUpBold', 'Back', 'Right', 'Top', 'TopLeft',
      'TopRight', 'Bottom', 'BottomLeft', 'BottomRight', 'DArrowLeft', 'DArrowRight',
      'CaretBottom', 'CaretLeft', 'CaretRight', 'CaretTop', 'DCaret', 'Refresh',
      'RefreshLeft', 'RefreshRight', 'Upload', 'UploadFilled', 'Download', 'Check',
      'Checked', 'CircleCheck', 'CircleCheckFilled', 'CircleClose', 'CircleCloseFilled',
      'CirclePlus', 'CirclePlusFilled', 'Close', 'CloseBold', 'Plus', 'Minus', 'Remove',
      'RemoveFilled', 'Delete', 'DeleteFilled', 'Search', 'Filter', 'Sort', 'SortDown',
      'SortUp', 'Expand', 'Fold', 'FullScreen', 'Loading', 'More', 'MoreFilled', 'Switch',
      'SwitchButton', 'SwitchFilled', 'TurnOff', 'Open', 'Link', 'View', 'Hide', 'Select',
      'SemiSelect', 'Share', 'ZoomIn', 'ZoomOut', 'InfoFilled', 'SuccessFilled', 'Failed',
      'Warning', 'WarningFilled', 'WarnTriangleFilled',
    ],
  },
  {
    key: 'food', label: '餐饮食物', icons: [
      'Apple', 'Burger', 'Cherry', 'Chicken', 'Dessert', 'Dish', 'DishDot', 'Food',
      'ForkSpoon', 'Fries', 'Grape', 'IceCream', 'IceCreamRound', 'IceCreamSquare',
      'IceDrink', 'IceTea', 'KnifeFork', 'Lollipop', 'MilkTea', 'Mug', 'Orange', 'Pear',
      'Sugar', 'Watermelon', 'Coffee', 'CoffeeCup', 'ColdDrink', 'HotWater', 'Goblet',
      'GobletFull', 'GobletSquare', 'GobletSquareFull', 'Bowl', 'Eleme', 'ElemeFilled',
      'TakeawayBox',
    ],
  },
  {
    key: 'other', label: '其他', icons: [
      'Aim', 'AlarmClock', 'Clock', 'Stopwatch', 'Timer', 'Watch', 'QuartzWatch', 'Bicycle',
      'Ship', 'Van', 'Cpu', 'FirstAidKit', 'Flag', 'Lightning', 'Magnet', 'Pointer',
      'Platform', 'NoSmoking', 'Smoking', 'ToiletPaper', 'Refrigerator', 'Star',
      'StarFilled', 'Collection', 'CollectionTag', 'Help', 'HelpFilled', 'QuestionFilled',
      'Lock', 'Unlock', 'Key', 'MagicStick', 'ElementPlus', 'Baseball', 'Basketball',
      'Football', 'Soccer',
    ],
  },
];

const favoriteIcons = FAVORITE_CANDIDATES.filter(n => EP_ICON_NAME_SET.has(n));
const favoriteSet = new Set(favoriteIcons);

/** 选择器实际使用的分组（含置顶「常用」，成员去重；未入组的新图标自动并入「其他」兜底） */
export const EP_ICON_GROUPS: EpIconGroup[] = [
  { key: 'favorite', label: '常用', icons: favoriteIcons },
  ...RAW_GROUPS.map(g => ({
    key: g.key,
    label: g.label,
    icons: g.icons.filter(n => EP_ICON_NAME_SET.has(n) && !favoriteSet.has(n)),
  })),
];

//未入组图标兜底并入「其他」（EP 升级带来新图标时不丢失，只是暂归其他组）
const groupedSet = new Set(EP_ICON_GROUPS.flatMap(g => g.icons));
const ungrouped = EP_ICON_NAMES.filter(n => !groupedSet.has(n));
if (ungrouped.length > 0) {
  const other = EP_ICON_GROUPS.find(g => g.key === 'other');
  if (other) {
    other.icons.push(...ungrouped);
  }
}
