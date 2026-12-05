-- 表格外观预设方案：预设库与样式分开存，样式列不动
-- 执行库：scm_tenant_20250519_001（只改租户库，scm_manager 不执行）
ALTER TABLE s_table_style_config
    ADD COLUMN preset_json MEDIUMTEXT NULL COMMENT '预设方案 JSON';
