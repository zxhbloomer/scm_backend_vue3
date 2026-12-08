package com.xinyirun.scm.core.system.mapper;

import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 键值明细批量查询的返回列契约。
 *
 * 抽屉要区分已入库行与新增行、要回传乐观锁版本号，所以这查询必须带 id 与 dbversion。
 */
class SDictDataMapperSqlTest {

    private String selectItemsSql() throws NoSuchMethodException {
        Method m = SDictDataMapper.class.getMethod("selectItemsByDictTypeIds", List.class);
        return m.getAnnotation(Select.class).value()[0].replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("键值明细查询带主键 id")
    void selectItemsReturnsId() throws NoSuchMethodException {
        assertTrue(selectItemsSql().contains("t.id,"), "缺少 t.id，抽屉无法区分已入库行与新增行");
    }

    @Test
    @DisplayName("键值明细查询带乐观锁版本号 dbversion")
    void selectItemsReturnsDbversion() throws NoSuchMethodException {
        assertTrue(selectItemsSql().contains("t.dbversion"), "缺少 t.dbversion，键值更新会丢乐观锁");
    }
}
