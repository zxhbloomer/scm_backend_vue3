package com.xinyirun.scm.controller.sys.table;

import com.xinyirun.scm.bean.system.ao.result.JsonResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.ResultUtil;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.common.annotations.SysLogAnnotion;
import com.xinyirun.scm.core.system.service.sys.table.ISTableStyleConfigService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 表格外观与分页配置接口。
 *
 * <p>只有取与存两个动作：前端进入页面取一次，点保存时整体提交。配置是「页面 × 登录人」一整套，
 * 没有按字段增删的粒度，因此不提供列表与删除接口。
 *
 * <p>取配置不校验必填项：没有保存过的页面要能安静地拿到空结果，由前端套默认外观；
 * 保存才校验 page_code 与 style_json，让脏请求在进入服务前被挡下。
 */
@RestController
@RequestMapping("/api/v1/table/style")
public class STableStyleConfigController {

    @Autowired
    private ISTableStyleConfigService service;

    /**
     * 取当前登录人在某页面保存过的外观配置。
     *
     * @param vo - 只需要 page_code；整个对象允许不传
     * @returns 保存过的配置；没有保存过时 data 为空，前端按默认外观处理
     */
    @SysLogAnnotion("获取表格外观与分页配置")
    @PostMapping("/get")
    @ResponseBody
    public ResponseEntity<JsonResultAo<STableStyleConfigVo>> get(@RequestBody(required = false) STableStyleConfigVo vo) {
        String pageCode = vo == null ? null : vo.getPage_code();
        STableStyleConfigVo result = service.get(pageCode);
        return ResponseEntity.ok().body(ResultUtil.OK(result));
    }

    /**
     * 保存当前登录人在某页面的外观配置，已有记录覆盖。
     *
     * @param vo - 带 page_code 与 style_json，两者都不能为空
     * @returns 写入后重新读出的配置，含主键与更新时间
     */
    @SysLogAnnotion("保存表格外观与分页配置")
    @PostMapping("/save")
    @ResponseBody
    public ResponseEntity<JsonResultAo<STableStyleConfigVo>> save(@RequestBody @Valid STableStyleConfigVo vo) {
        STableStyleConfigVo result = service.save(vo);
        return ResponseEntity.ok().body(ResultUtil.OK(result));
    }
}
