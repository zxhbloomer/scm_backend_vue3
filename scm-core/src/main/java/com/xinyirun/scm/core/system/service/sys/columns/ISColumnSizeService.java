package com.xinyirun.scm.core.system.service.sys.columns;


import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.columns.SColumnSizeEntity;
import com.xinyirun.scm.bean.system.ao.result.DeleteResultAo;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeBatchVo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;

import java.util.List;

/**
 * <p>
 * 表格列宽 服务类
 * </p>
 *
 * @author zxh
 * @since 2020-06-09
 */
public interface ISColumnSizeService extends IService<SColumnSizeEntity> {

    /**
     * 获取列表，页面查询
     */
    List<SColumnSizeVo> getData(SColumnSizeVo searchCondition) ;

    /**
     * 保存一整页的列宽：同一事务内先删掉本页本员工的旧宽度，再按入参整批插入。
     *
     * @param batch 页面编号、员工号与要保留的列宽明细
     * @return 保存结果
     */
    UpdateResultAo<Boolean> savePageColumnSizeBatch(SColumnSizeBatchVo batch) ;

    /**
     * 清空本页本员工的全部列宽记录，并清掉这一页的列宽缓存。
     *
     * <p>没有记录时同样返回成功，前端不需要区分「原本就没有」和「刚删掉」。
     *
     * @param searchCondition 页面编号与员工号
     * @return 删除结果
     */
    DeleteResultAo<Boolean> deleteColumnsSize(SColumnSizeVo searchCondition) ;
}
