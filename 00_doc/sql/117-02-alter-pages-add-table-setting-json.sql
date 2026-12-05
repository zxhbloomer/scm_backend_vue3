-- 表格外观预设方案：页面级默认预设单独一列，不塞进 setting_json
-- 执行库：scm_tenant_20250519_001（只改租户库，scm_manager 不执行）
-- 存量：该列为空，无需回填；该页首次打开时由前端提交一次，此后以库中值为准
ALTER TABLE s_pages
    ADD COLUMN table_setting_json MEDIUMTEXT NULL COMMENT '表格外观与预设的页面默认设置';
