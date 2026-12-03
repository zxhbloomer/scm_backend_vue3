package com.xinyirun.scm.controller.sys.table;

import com.xinyirun.scm.bean.system.ao.result.JsonResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.ResultUtil;
import com.xinyirun.scm.bean.system.vo.sys.table.SColumnTemplateVo;
import com.xinyirun.scm.common.annotations.SysLogAnnotion;
import com.xinyirun.scm.core.system.service.sys.table.ISColumnTemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 列模板库控制器。
 */
@RestController
@RequestMapping("/api/v1/table/template")
public class SColumnTemplateController {

    @Autowired
    private ISColumnTemplateService service;

    @SysLogAnnotion("获取列模板列表")
    @PostMapping("/list")
    @ResponseBody
    public ResponseEntity<JsonResultAo<List<SColumnTemplateVo>>> list(@RequestBody(required = false) SColumnTemplateVo vo) {
        List<SColumnTemplateVo> list = service.list(vo == null ? null : vo.getPage_code());
        return ResponseEntity.ok().body(ResultUtil.OK(list));
    }

    @SysLogAnnotion("保存列模板")
    @PostMapping("/save")
    @ResponseBody
    public ResponseEntity<JsonResultAo<SColumnTemplateVo>> save(@RequestBody SColumnTemplateVo vo) {
        return ResponseEntity.ok().body(ResultUtil.OK(service.save(vo)));
    }

    @SysLogAnnotion("删除列模板")
    @PostMapping("/delete")
    @ResponseBody
    public ResponseEntity<JsonResultAo<Void>> delete(@RequestBody SColumnTemplateVo vo) {
        service.delete(vo == null ? null : vo.getId());
        return ResponseEntity.ok().body(ResultUtil.<Void>OK(null));
    }
}
