package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import com.baomidou.mybatisplus.annotation.TableField;
import com.xinyirun.scm.bean.entity.sys.pages.SPagesEntity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 页面默认预设存在 s_pages.table_setting_json 列，实体必须逐字带上这一列，
 * 否则读页面默认永远是 null，首次打开也写不进去。
 */
class SPagesTableSettingFieldTest {

    @Test
    void 页面实体新增页面默认设置字段() throws Exception {
        Field field = SPagesEntity.class.getDeclaredField("table_setting_json");
        assertEquals(String.class, field.getType());
    }

    @Test
    void 页面默认设置字段带表列名() throws Exception {
        Field field = SPagesEntity.class.getDeclaredField("table_setting_json");
        TableField tableField = field.getAnnotation(TableField.class);
        assertNotNull(tableField, "table_setting_json 必须标注 @TableField");
        assertEquals("table_setting_json", tableField.value());
    }
}