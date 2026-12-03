CREATE TABLE `s_column_template` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `page_code` varchar(64) NOT NULL COMMENT '所属页面标识，恒为当前页面标识，不允许空串',
  `staff_id` bigint NOT NULL DEFAULT '0' COMMENT '归属人；系统模板恒为 0',
  `is_system` tinyint NOT NULL DEFAULT '0' COMMENT '0 我的模板，1 系统模板',
  `tpl_name` varchar(64) NOT NULL DEFAULT '' COMMENT '模板名称',
  `remark` varchar(255) DEFAULT NULL COMMENT '说明，写明适用场景',
  `column_count` int NOT NULL DEFAULT '0' COMMENT '模板包含的列数，由 payload 算出',
  `payload` longtext NOT NULL COMMENT '列定义快照 JSON，含 columns 与每列的 panel',
  `sample_json` longtext COMMENT '预览示例行：单个行对象 JSON，只含模板引用到的字段',
  `c_time` datetime DEFAULT NULL COMMENT '创建时间',
  `c_id` bigint DEFAULT NULL COMMENT '创建人',
  `u_time` datetime DEFAULT NULL COMMENT '更新时间',
  `u_id` bigint DEFAULT NULL COMMENT '更新人',
  `dbversion` int DEFAULT NULL COMMENT '版本号',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_column_template` (`page_code`,`staff_id`,`is_system`,`tpl_name`),
  KEY `idx_column_template_list` (`page_code`,`is_system`,`staff_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='列模板库';
