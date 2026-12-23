/**封装高级查询条件
 * ​
 */
export interface QueryNode {
  model: "DATE" | "TYPES" | "TAGS" | "ACCURATE"; //类型
  val: Array<string>; //条件
}
