/**
 * 格式化文件大小：
 *
 * 用于el-table-column 的 :formatter="dic.formatFileSize" 转义数据列表数据值
 * @param _row 行数据
 * @param _column 列信息
 * @param cellValue 文件大小（字节）
 * @returns 格式化的文件大小字符串
 */
const formatFileSize = (_row: never, _column: never, cellValue: number): string => {
  const units = ['B', 'KB', 'MB', 'GB'];
  let unitIndex = 0;
  let size = cellValue;

  // Determine the appropriate unit
  while (size >= 1024 && unitIndex < units.length - 1) {
      size /= 1024;
      unitIndex++;
  }

  // Format the size to two decimal places and append the unit
  return `${size.toFixed(2)} ${units[unitIndex]}`;
};

export default { formatFileSize };
