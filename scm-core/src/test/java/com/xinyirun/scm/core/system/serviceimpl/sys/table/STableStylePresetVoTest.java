package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.xinyirun.scm.bean.system.vo.sys.table.STableColumnConfigVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableConfigSaveAllVo;
import com.xinyirun.scm.bean.system.vo.sys.table.STableStylePresetVo;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 预设出入参只搬运个人库与页面默认两份 JSON，不持有任何预设取值。
 * 模板列由前端生成后随 JSON 一起提交，出入参里不再单独接列。
 */
class STableStylePresetVoTest {

    @Test
    void 出参不再带模板列字段() {
        assertThrows(NoSuchFieldException.class, () -> STableStylePresetVo.class.getDeclaredField("columns"),
                "模板列改由前端生成后放进 JSON，出入参不单独接列");
    }

    @Test
    void 出参带页面默认字段() throws Exception {
        Field pageDefault = STableStylePresetVo.class.getDeclaredField("page_default_json");
        assertEquals(String.class, pageDefault.getType());

        assertNotNull(STableStylePresetVo.class.getDeclaredField("page_code"));
        assertNotNull(STableStylePresetVo.class.getDeclaredField("preset_json"));
        assertNotNull(STableStylePresetVo.class.getDeclaredField("initialized"));
        assertNotNull(STableStylePresetVo.class.getDeclaredField("u_time"));

        Field pageCode = STableStylePresetVo.class.getDeclaredField("page_code");
        assertEquals("页面标识不能为空，请刷新页面后重试", pageCode.getAnnotation(NotBlank.class).message());
        assertEquals(64, pageCode.getAnnotation(Size.class).max());
    }

    @Test
    void 一次保存的入参五项齐全且只有页面标识必填() throws Exception {
        for (String name : new String[]{"page_code", "style_json", "columns", "preset_json", "page_default_json"}) {
            assertNotNull(STableConfigSaveAllVo.class.getDeclaredField(name), name + " 字段缺失");
        }

        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        STableConfigSaveAllVo vo = new STableConfigSaveAllVo();
        vo.setPage_code("").setStyle_json(null).setColumns(null).setPreset_json(null).setPage_default_json(null);
        var violations = validator.validate(vo);
        assertEquals(1, violations.size(), "只有页面标识必填，其它四项可为空");
        assertEquals("页面标识不能为空，请刷新页面后重试", violations.iterator().next().getMessage());
    }
}