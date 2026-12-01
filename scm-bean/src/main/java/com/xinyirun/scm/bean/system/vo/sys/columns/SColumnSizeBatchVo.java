package com.xinyirun.scm.bean.system.vo.sys.columns;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 页面列宽的整批保存入参。
 *
 * <p>一次请求带一整页要保留的列宽，服务端按页面与员工整页重写，不再逐列单条更新。
 */
@Data
@NoArgsConstructor
public class SColumnSizeBatchVo implements Serializable {

    private static final long serialVersionUID = -3640578120064128553L;

    /**
     * 页面编号，与前端列设置弹窗使用的 pageCode 同值。
     */
    private String page_code;

    /**
     * 员工号，由控制器从登录会话取到后填入，前端传值不采用。
     */
    private Long staff_id;

    /**
     * 本页要保留的列宽明细。
     *
     * <p>只接受数组：空数组表示这一页的所有列都不设宽度（整页清空）；传 null 或请求体里没有该字段一律拒绝，
     * 避免请求体缺少字段时把整页宽度静默删掉。数组里的 null 元素跳过，全部元素都是 null 时整批拒绝。
     */
    private List<SColumnSizeVo> items;

    /**
     * 缓存键，由控制器按页面编号与员工号拼好后填入，前端传值不采用。
     */
    private String cache_key;
}
