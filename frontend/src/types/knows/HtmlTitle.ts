/**知识标题的封装
 * ​
index: 12
level: 3
mark: "H3"
title: "3.3 测试执行与报告"
 */
export interface HtmlTitle {
  title: string; //标题
  mark: string; //html标签人H1，H2
  level: number; //层级
  index: number; //索引号，每条标题按顺序索引，如1，2，3，4
}
