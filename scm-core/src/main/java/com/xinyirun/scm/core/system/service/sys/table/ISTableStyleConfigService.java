package com.xinyirun.scm.core.system.service.sys.table;

import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;

/**
 * 表格外观与分页配置的读写服务。
 *
 * <p>配置是「页面 × 登录人」一整套，没有按字段增删的粒度，因此这里只有取与存两件事。
 */
public interface ISTableStyleConfigService extends IService<STableStyleConfigEntity> {

    /**
     * 取当前登录人在指定页面上的外观配置。
     *
     * @param pageCode - 页面标识，空白时视为没有配置
     * @returns 保存过的配置；没有保存过或取不到登录信息时返回 null，调用方按默认外观处理
     */
    STableStyleConfigVo get(String pageCode);

    /**
     * 保存外观配置：已有记录覆盖，没有则新增。
     *
     * @param vo - 至少带 page_code 与 style_json；归属人由服务端按当前登录人写入
     * @returns 写入后重新读出的配置
     */
    STableStyleConfigVo save(STableStyleConfigVo vo);
}
