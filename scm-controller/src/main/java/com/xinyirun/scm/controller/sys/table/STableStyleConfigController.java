package com.xinyirun.scm.controller.sys.table;

import com.xinyirun.scm.bean.system.ao.result.JsonResultAo;
import com.xinyirun.scm.bean.system.result.utils.v1.ResultUtil;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;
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
 * 表格外观、列与预设接口。
 *
 * <p>外观与预设都是「页面 × 登录人」一整套，按整包取存，没有按字段增删的粒度，
 * 因此不提供列表与删除接口。取配置时没有保存过的页面安静返回空结果，由前端套默认值；
 * 保存才把 page_code 等必填项交给参数校验，让脏请求在进入服务前被挡下。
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

    /**
     * 取当前登录人在某页面的预设：个人库与页面默认两份整包原样返回，合并交给前端。
     *
     * @param vo - 只需要 page_code
     * @returns 预设与页面默认；没保存过时对应字段为空
     */
    @SysLogAnnotion("获取表格外观预设")
    @PostMapping("/preset/get")
    @ResponseBody
    public ResponseEntity<JsonResultAo<STableStylePresetVo>> getPreset(@RequestBody @Valid STableStylePresetVo vo) {
        STableStylePresetVo result = service.getPreset(vo);
        return ResponseEntity.ok().body(ResultUtil.OK(result));
    }

    /**
     * 保存当前登录人在某页面的预设：整包写入个人库，页面默认在库里为空时首次写入。
     *
     * @param vo - 带 page_code 与 preset_json
     * @returns 写入后的预设与页面默认
     */
    @SysLogAnnotion("保存表格外观预设")
    @PostMapping("/preset/save")
    @ResponseBody
    public ResponseEntity<JsonResultAo<STableStylePresetVo>> savePreset(@RequestBody @Valid STableStylePresetVo vo) {
        STableStylePresetVo result = service.savePreset(vo);
        return ResponseEntity.ok().body(ResultUtil.OK(result));
    }

    /**
     * 一次保存外观、列、预设与页面默认：哪项传了写哪项，空项不动。
     *
     * @param vo - 带 page_code，其余可空
     * @returns 写入后重新读出的外观配置
     */
    @SysLogAnnotion("保存表格外观、列与预设")
    @PostMapping("/save-all")
    @ResponseBody
    public ResponseEntity<JsonResultAo<STableStyleConfigVo>> saveAll(@RequestBody @Valid STableConfigSaveAllVo vo) {
        STableStyleConfigVo result = service.saveAll(vo);
        return ResponseEntity.ok().body(ResultUtil.OK(result));
    }
}
