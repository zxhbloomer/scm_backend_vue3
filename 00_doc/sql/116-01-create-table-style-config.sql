-- 表格外观与分页配置：一行是一人一页面
-- 页面按路由 meta.page_code 区分，同一页面下每个登录人各自一行，互不覆盖
CREATE TABLE IF NOT EXISTS s_table_style_config (
  id INT NOT NULL AUTO_INCREMENT COMMENT '主键',
  page_code VARCHAR(64) NOT NULL COMMENT '页面标识，来自路由 meta.page_code',
  staff_id BIGINT NOT NULL COMMENT '归属人，当前登录员工；样式按人保存',
  style_json TEXT NOT NULL COMMENT '外观与分页配置 JSON，含表头、斑马纹、悬浮、边框、行高、磨玻璃、固定列阴影与分页',
  c_time DATETIME DEFAULT NULL COMMENT '创建时间',
  c_id BIGINT DEFAULT NULL COMMENT '创建人',
  u_time DATETIME DEFAULT NULL COMMENT '更新时间',
  u_id BIGINT DEFAULT NULL COMMENT '更新人',
  dbversion INT DEFAULT 1 COMMENT '版本号，仅留痕，不做乐观锁',
  PRIMARY KEY (id),
  UNIQUE KEY uk_page_staff (page_code, staff_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表格外观与分页配置，一行是一人一页面';
