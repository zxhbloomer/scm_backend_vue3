package com.xinyirun.scm.core.system.service.sys.table;

import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.table.STableColumnRenderEntity;

import java.util.List;
import java.util.Map;

/**
 * 表格自定义列编排服务。
 *
 * <p>编排只跟着自定义列走，列名是唯一关联键，不做列级主键复用。
 */
public interface ISTableColumnRenderService extends IService<STableColumnRenderEntity> {

    /**
     * 按列名差异写入编排：已有行按库里现值更新，没有行新增。
     *
     * @param tableCode 表格编码
     * @param panelByName 列名到编排 JSON 的映射，只含自定义列
     */
    void savePanels(String tableCode, Map<String, String> panelByName);

    /**
     * 按列名差异写入编排，已有行用前端带回的版本号做条件更新。
     *
     * <p>版本号对不上说明这份编排在读出之后被改过，直接报冲突，让前端刷新后重做。
     *
     * @param tableCode 表格编码
     * @param panelByName 列名到编排 JSON 的映射，只含自定义列
     * @param dbversionByName 列名到前端带回的版本号的映射；缺这一项或值为 null 时按库里现值更新
     */
    void savePanels(String tableCode, Map<String, String> panelByName, Map<String, Integer> dbversionByName);

    /**
     * 删除本表已不存在的编排行。
     *
     * @param tableCode 表格编码
     * @param keepNames 仍存在的列名，可以为空集合，表示这一页已没有自定义列
     */
    void removeUnused(String tableCode, List<String> keepNames);

    /**
     * 删掉一张表的全部编排。
     *
     * @param tableCode 表格编码
     */
    void deleteByTableCode(String tableCode);
}
