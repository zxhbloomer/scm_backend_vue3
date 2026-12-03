package com.xinyirun.scm.core.system.service.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;

import java.util.List;

/**
 * 列模板库的读写服务。
 *
 * <p>模板是整份列定义的快照，套用时只读不改；因此这里只有保存、删除、列表三件事，
 * 没有按列维度的增删。
 */
public interface ISColumnTemplateService {

    /**
     * 查当前页面可见的模板：系统模板全员可见，我的模板仅本人可见，系统模板排在前面。
     *
     * @param pageCode 页面标识，空值时返回空列表
     * @return 模板清单，含卡片展示与选用所需的字段
     */
    List<SColumnTemplateVo> list(String pageCode);

    /**
     * 保存模板：id 为空是新建，有值是按 id 覆盖。
     *
     * @param vo 模板内容，save_as_system 只在新建时生效
     * @return 写入后的 id、最终名称、归属标记与列数
     */
    SColumnTemplateVo save(SColumnTemplateVo vo);

    /**
     * 删除模板：系统模板与别人的模板都不许删。
     *
     * @param id 模板主键
     */
    void delete(Long id);
}
