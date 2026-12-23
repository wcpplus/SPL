/**
 * R52 测试录入偏好：打开「数据录入」窗时，是否自动按评价单元铺空白样本草稿卡。
 * 纯前端本地偏好（localStorage，不入库、不随人档案/方案走），默认开；
 * 仅控制窗内草稿生成，样本落库仍由「存入测试数据」显式触发——空票不进库，
 * 人卡徽标/R17 缺数预检/偏差告警语义均不受影响。
 */
const AUTO_FILL_KEY = 'perf.tdata.autoFillUnits';

export const tdataAutoFillPref = {
  /**缺省或存储异常均视为开（复选框默认选中）*/
  get(): boolean {
    try {
      return localStorage.getItem(AUTO_FILL_KEY) !== '0';
    } catch {
      return true;
    }
  },
  set(on: boolean): void {
    try {
      localStorage.setItem(AUTO_FILL_KEY, on ? '1' : '0');
    } catch {
      /* 隐私模式等不可写场景：偏好回落默认，不阻断录入流程 */
    }
  },
};
