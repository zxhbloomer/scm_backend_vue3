package com.xinyirun.scm.controller.sys.columns;

import com.xinyirun.scm.bean.system.ao.result.JsonResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.ResultUtil;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeBatchVo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;
import com.xinyirun.scm.common.annotations.SysLogAnnotion;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.service.sys.columns.ISColumnSizeService;
import com.xinyirun.scm.core.system.utils.columns.ColumnsCacheKey;
import com.xinyirun.scm.framework.base.controller.system.v1.SystemBaseController;
// import io.swagger.annotations.Api;
// import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author zhangxh
 */
@RestController
@RequestMapping(value = "/api/v1/columns")
@Slf4j
// @Api(tags = "vue页面上表格列宽度相关")
public class ColumnsController extends SystemBaseController {

    @Autowired
    private ISColumnSizeService service;

    @SysLogAnnotion("根据查询条件，vue页面上表格列宽度信息")
    // @ApiOperation(value = "根据参数id，vue页面上表格列宽度信息")
    @PostMapping("/list")
    @ResponseBody
    public ResponseEntity<JsonResultAo<List<SColumnSizeVo>>> list(@RequestBody SColumnSizeVo searchCondition) {
        // 获取员工id
        searchCondition.setStaff_id(getUserSessionStaffId());
        // 查询用的键由 ColumnsCacheKey 拼出，与保存、删除保持同一拼法
        searchCondition.setCache_key(requireCacheKey(searchCondition.getPage_code(), searchCondition.getStaff_id()));
        List<SColumnSizeVo> entity = service.getData(searchCondition);
        return ResponseEntity.ok().body(ResultUtil.OK(entity));
    }

    @SysLogAnnotion("保存自定义列宽度")
    // @ApiOperation(value = "更新保存")
    @PostMapping("/save")
    @ResponseBody
    public ResponseEntity<JsonResultAo<String>> savePageColumnSizeBatch(@RequestBody SColumnSizeBatchVo batch) {
        // 员工号只采用会话里的值，请求里传什么都不采信
        batch.setStaff_id(getUserSessionStaffId());
        // 清理缓存用的键必须与查询时写进去的那个一致，否则保存后刷新仍读到旧宽度
        batch.setCache_key(requireCacheKey(batch.getPage_code(), batch.getStaff_id()));
        // 保存失败会在 Service 里抛异常，这里能走到就是成功
        service.savePageColumnSizeBatch(batch);
        return ResponseEntity.ok().body(ResultUtil.OK("更新成功","更新成功"));
    }


    @SysLogAnnotion("删除自定义列宽度")
    @PostMapping("/delete")
    @ResponseBody
    public ResponseEntity<JsonResultAo<String>> deleteColumnsSize(@RequestBody SColumnSizeVo bean) {
        // 获取员工id
        bean.setStaff_id(getUserSessionStaffId());
        // 与查询、保存共用同一个键拼法
        bean.setCache_key(requireCacheKey(bean.getPage_code(), bean.getStaff_id()));
        service.deleteColumnsSize(bean);
        return ResponseEntity.ok().body(ResultUtil.OK("删除成功","删除成功"));
    }

    /**
     * 取缓存键，页面编号为空时当场报错。
     *
     * <p>键为空会让这次请求落到「库名::null」这种共用键上，可能读到或清掉不属于它的缓存，
     * 所以在进入缓存注解之前就拒绝。
     */
    private String requireCacheKey(String pageCode, Long staffId) {
        String cacheKey = ColumnsCacheKey.of(pageCode, staffId);
        if (cacheKey == null) {
            throw new BusinessException("page_code 不能为空");
        }
        return cacheKey;
    }
}
