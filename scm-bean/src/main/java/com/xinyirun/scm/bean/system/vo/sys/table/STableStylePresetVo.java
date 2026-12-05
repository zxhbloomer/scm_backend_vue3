package com.xinyirun.scm.bean.system.vo.sys.table;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 预设方案的入参与出参。
 * 个人库与页面默认是两份数据，本类只做搬运，不合并不补缺；
 * preset_json 与 page_default_json 均为整包 JSON 字符串。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class STableStylePresetVo implements Serializable {

    private static final long serialVersionUID = 202612040001L;

    @NotBlank(message = "页面标识不能为空，请刷新页面后重试")
    @Size(max = 64, message = "页面标识过长")
    private String page_code;

    private String preset_json;

    /** 页面默认预设的整包 JSON；未初始化过为 null */
    private String page_default_json;

    /** 页面默认这一列是否已有值 */
    private Boolean initialized;

    private LocalDateTime u_time;
}