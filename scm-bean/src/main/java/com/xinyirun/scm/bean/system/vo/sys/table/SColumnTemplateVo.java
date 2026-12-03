package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 列模板库的出入参。
 *
 * <p>列表接口按它逐行返回；保存接口用它收参数。列数与模板内容由服务端按 payload 算出，
 * 前端不传 column_count。u_id 与 dbversion 只建表保留，不出参。
 */
@Data
public class SColumnTemplateVo implements Serializable {

    private static final long serialVersionUID = 202612010002L;

    /**
     * 主键；保存时为空表示新增，有值表示覆盖这条
     */
    private Long id;

    /**
     * 所属页面标识，按它过滤出本页面的模板
     */
    private String page_code;

    /**
     * 归属人；系统模板为 0
     */
    private Long staff_id;

    /**
     * 0 我的模板，1 系统模板；由服务端判定，前端按它决定是否显示删除与「另存」选项
     */
    private Integer is_system;

    /**
     * 模板名称
     */
    private String tpl_name;

    /**
     * 说明，写明适用场景
     */
    private String remark;

    /**
     * 模板包含的列数，卡片上用来显示「N 列」
     */
    private Integer column_count;

    /**
     * 列定义快照 JSON，前端解析后取每列的列名、宽度与编排内容
     */
    private String payload;

    /**
     * 预览示例行 JSON，卡片用它直接渲染出内容；没有示例数据时为空
     */
    private String sample_json;

    /**
     * 创建时间；固定按北京时间序列化，避免前端拿到数组形式
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime c_time;

    /**
     * 创建人
     */
    private Long c_id;

    /**
     * 更新时间，卡片显示「更新于」用
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime u_time;

    /**
     * 保存入参：true 表示这次保存为系统模板；只在新增时生效，覆盖时不看这个值
     */
    private Boolean save_as_system;
}
