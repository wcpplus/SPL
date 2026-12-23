/**
 * 从AI返回的内容中提取分类ID数组
 * @param input - AI返回的原始字符串（应为JSON格式的字符串数组）
 * @returns 分类ID字符串数组，若解析失败则返回空数组
 */
function extractJsonBlock(input: string): string | null {
  const str = input;
  const startIdx = str.search(/\{|\[/);
  if (startIdx === -1) return null;

  const openChar = str[startIdx];
  const closeChar = openChar === '{' ? '}' : ']';

  let depth = 0;
  let inString: string | false = false;
  let escape = false;
  for (let i = startIdx; i < str.length; i++) {
    const ch = str[i];
    if (escape) {
      escape = false;
      continue;
    }
    if (ch === '\\') {
      escape = true;
      continue;
    }
    if (ch === '"' || ch === "'") {
      // 切换 inString 状态（仅在未转义时）
      if (inString === false) {
        inString = ch;
      } else if (inString === ch) {
        inString = false;
      }
      continue;
    }
    if (inString) continue;
    if (ch === openChar) depth++;
    else if (ch === closeChar) {
      depth--;
      if (depth === 0) {
        return str.substring(startIdx, i + 1);
      }
    }
  }
  return null;
}

function tryParseJson(input: string): unknown {
  try {
    return JSON.parse(input);
  } catch (e) {
    try {
      const normalized = input.replace(/'(.*?)'/g, '"$1"');
      return JSON.parse(normalized);
    } catch {
      throw e; // 抛出原始错误
    }
  }
}

function jsonToArray(input: string): string[] {
  // 防御性 trim
  const raw = (input || '').trim();
  if (!raw) return [];

  // 先尝试直接解析（多数情况）
  try {
    const direct = tryParseJson(raw);
    if (Array.isArray(direct) && (direct as unknown[]).every((it) => typeof it === 'string')) return direct as string[];
  } catch {
    // 继续后续容错流程
  }

  // 提取第一个 JSON 块（对象或数组）
  const block = extractJsonBlock(raw);
  if (block) {
    try {
      const parsed = tryParseJson(block);
      if (Array.isArray(parsed) && (parsed as unknown[]).every((it) => typeof it === 'string')) return parsed as string[];
      // 如果是对象并包含某些常见字段，也尝试从对象中提取数组字段
      if (parsed && typeof parsed === 'object') {
        // 找到第一个值为数组的字段且为字符串数组
        const obj = parsed as Record<string, unknown>;
        for (const k of Object.keys(obj)) {
          const v = obj[k];
          if (Array.isArray(v) && (v as unknown[]).every((it) => typeof it === 'string')) return v as string[];
        }
      }
    } catch (err) {
      console.error('错误：从提取块解析 JSON 失败，块内容：', block, '\n错误：', err);
    }
  }

  console.error('错误：无法从AI响应中解析分类ID，原始输入为：', input);
  return [];
}
// 导出封装好的方法
export default {
  jsonToArray,
};
