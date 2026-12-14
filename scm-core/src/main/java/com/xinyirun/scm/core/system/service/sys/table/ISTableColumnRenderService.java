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
     * 按员工写入或清理编排，供系统默认列维护时把默认编排落到指定员工名下。
     *
     * @param staffId 编排所属员工ID；0 表示系统默认
     * @param tableCode 表格编码
     * @param panelByName 列名到编排 JSON 的映射
     * @param dbversionByName 列名到期望版本号的映射；缺项时按该员工库里现有版本更新
     */
    void savePanels(Long staffId, String tableCode, Map<String, String> panelByName, Map<String, Integer> dbversionByName);

    /**
     * 清理指定员工在该表的无用编排。
     *
     * @param staffId 编排所属员工ID；0 表示系统默认
     * @param tableCode 表格编码
     * @param keepNames 仍需保留的列名
     */
    void removeUnused(Long staffId, String tableCode, List<String> keepNames);

    /**
     * 删掉一张表的全部编排。
     *
     * @param tableCode 表格编码
     */
    void deleteByTableCode(String tableCode);
}
