/**
 * E2E 常量。API 基址默认取开发机 LAN 后端（index.html data-config-base-url），
 * 可用环境变量 E2E_API 覆盖。
 */
export const API_BASE = process.env.E2E_API || 'http://192.168.31.43:8180/farm2/api';

/**
 * 所有 E2E 数据统一前缀（prokey/indkey/grpkey/unitkey/名称），便于清理与识别。
 * 必须小写字母开头（后端 key 规则 ^[a-z]）。
 */
export const PREFIX = 'e2e_';

export const ACCOUNT = { loginname: 'sysadmin', password: '111111' };
