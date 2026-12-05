package com.xinyirun.scm.core.system.service.sys.table;

import com.baomidou.mybatisplus.spring.service.IService;
import com.xinyirun.scm.bean.entity.sys.table.STableStyleConfigEntity;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStyleConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;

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

    /**
     * 取页面外观预设：纯读，不写库、不补缺。
     *
     * @param vo - 至少带 page_code
     * @returns 页面默认与个人库的预设整包；取不到登录人、页面标识为空或过长时抛业务异常
     */
    STableStylePresetVo getPreset(STableStylePresetVo vo);

    /**
     * 保存页面外观预设：整包写库，页面默认在库里为空时可首次写入。
     *
     * @param vo - 至少带 page_code 与 preset_json；归属人由服务端按当前登录人写入
     * @returns 写入后的预设
     */
    STableStylePresetVo savePreset(STableStylePresetVo vo);

    /**
     * 一次保存外观、列、预设与页面默认：哪项传了写哪项，空项不动。
     *
     * @param vo - 至少带 page_code；style_json、columns、preset_json、page_default_json 均可空
     * @returns 写入后重新读出的外观配置
     */
    STableStyleConfigVo saveAll(STableConfigSaveAllVo vo);
}
