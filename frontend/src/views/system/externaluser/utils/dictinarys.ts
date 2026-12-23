import farmTableUtils from '@/hook/farmTableUtils';
const dic = {
    formatSOURCE: (row: any) => {
        const map: { [key: string]: string } = {
            'WECOM': '企业微信',
            'DINGTALK': '钉钉',
            'FEISHU': '飞书'
        };
        return map[row.SOURCE] || row.SOURCE;
    },
    formatSTATE: (row: any) => {
        // v0.4.3：对外三态展示。STATE 落库仍是二值（1=正常 9=已失效），
        // "已绑定/未绑定"由 LOGINNAME 是否为空派生，不单独落状态码（避免双事实源）
        if (row.STATE === '9') return '已失效';
        if (row.STATE === '1') return row.LOGINNAME ? '已绑定' : '未绑定';
        return row.STATE || '';
    },
    /** v0.4.3：状态对应的 el-tag type（与 formatSTATE 配套） */
    tagTypeSTATE: (row: any): 'success' | 'warning' | 'danger' | 'info' => {
        if (row.STATE === '9') return 'danger';   // 已失效=红
        if (row.STATE === '1') return row.LOGINNAME ? 'success' : 'warning';  // 已绑定=绿 / 未绑定=橙（待办）
        return 'info';
    },
    /** v0.4.3：用户状态（绑定的 LOCAL_USER.STATE，由后端查询时追加 USERSTATE 字段），未绑定显示 — */
    formatUSERSTATE: (row: any) => {
        if (!row.LOGINNAME) return '—';
        // 9=已删除（逻辑删除）：可能出现在"用户管理页删了本地用户但绑定未清"的悬空场景
        const map: { [key: string]: string } = { '1': '启用', '8': '停用', '9': '已删除' };
        return map[row.USERSTATE] || row.USERSTATE || '—';
    },
    /** v0.4.3：用户状态对应的 el-tag type（与 formatUSERSTATE 配套） */
    tagTypeUSERSTATE: (row: any): 'success' | 'danger' | 'info' => {
        if (row.USERSTATE === '1') return 'success';  // 启用=绿
        if (row.USERSTATE === '8' || row.USERSTATE === '9') return 'danger';  // 停用/已删除=红
        return 'info';
    },
    /** v0.4.2 优化：创建时间格式化（yyyy-MM-dd HH:mm:ss） */
    formatTime: (row: any) => {
        return farmTableUtils.formatDateTime(row.CTIME);
    }
};

export default dic;
