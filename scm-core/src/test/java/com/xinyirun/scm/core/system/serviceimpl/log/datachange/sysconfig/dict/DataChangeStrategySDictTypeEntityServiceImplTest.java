package com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict;

import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.SDataChangeLogDetailVo;
import com.xinyirun.scm.common.annotations.DataChangeEntityAnnotation;
import com.xinyirun.scm.core.system.mapper.master.user.MStaffMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictTypeMapper;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.mapping.BoundSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 字典类型表变更记录的取值测试。
 *
 * 这些用例守着三件容易在改动中悄悄坏掉的事情：
 * 一是新增、修改、删除三条写入路径都能取到值，任何一条取不到，页面上就少一段历史，而且不会有报错；
 * 二是批量路径与单条路径的参数包装不同，两边都要认；
 * 三是实体上的注解要指向真实存在的组件类，指错了不会编译失败，只会在运行时没有记录。
 *
 * 用例只测本类的取值，不启动 Spring，也不连数据库。
 */
class DataChangeStrategySDictTypeEntityServiceImplTest {

    private DataChangeStrategySDictTypeEntityServiceImpl strategy;
    private SDictTypeMapper dictTypeMapper;

    @BeforeEach
    void setUp() {
        strategy = new DataChangeStrategySDictTypeEntityServiceImpl();
        dictTypeMapper = mock(SDictTypeMapper.class);
        strategy.dictTypeMapper = dictTypeMapper;
        strategy.staffMapper = mock(MStaffMapper.class);
    }

    /** 构造一个只带参数对象的绑定语句，模拟 MyBatis 交给策略类的入参 */
    private BoundSql boundSqlCarrying(Object parameter) {
        BoundSql boundSql = mock(BoundSql.class);
        when(boundSql.getParameterObject()).thenReturn(parameter);
        return boundSql;
    }

    /** 一条典型的字典类型记录，主键与编码取固定值，便于断言 */
    private SDictTypeEntity sampleEntity() {
        SDictTypeEntity entity = new SDictTypeEntity();
        entity.setId(9L);
        entity.setCode("sys_delete_type");
        entity.setName("删除类型");
        return entity;
    }

    /** 新增时入参就是实体本身，记录里的主键、单号、实体类名都应来自这条实体 */
    @Test
    void insert_takesValuesFromPassedEntity() {
        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleEntity()));
        assertNotNull(vo);
        assertEquals(Integer.valueOf(9), vo.getTable_id());
        assertEquals("sys_delete_type", vo.getOrder_code());
        assertEquals(SDictTypeEntity.class.getName(), vo.getEntity_name());
    }

    /** 列清单来自实体注解，标签少一个页面上就少一列中文名，因此把数量钉住 */
    @Test
    void insert_collectsFourLabelledColumns() {
        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleEntity()));
        assertNotNull(vo.getTableColumns());
        assertEquals(4, vo.getTableColumns().getColumns().size());
        assertEquals("s_dict_type", vo.getTableColumns().getTable_name());
    }

    /** 批量修改把实体放在 et 键里，这条路径不认就会整批没有记录 */
    @Test
    void updateBefore_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleEntity());
        when(dictTypeMapper.selectById(9L)).thenReturn(sampleEntity());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap));

        assertNotNull(vo);
        assertEquals(Integer.valueOf(9), vo.getTable_id());
        assertEquals("sys_delete_type", vo.getOrder_code());
    }

    /** 单条按主键修改把实体同时放在 param1 键里，这条路径与批量路径不同源 */
    @Test
    void updateBefore_readsEntityUnderParam1Key() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put("param1", sampleEntity());
        when(dictTypeMapper.selectById(9L)).thenReturn(sampleEntity());

        assertNotNull(strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap)));
    }

    /** 修改后取的是入参实体，不查库，因此这里不设查询返回值也能拿到内容 */
    @Test
    void updateAfter_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleEntity());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByUpdateAfter(boundSqlCarrying(paramMap));

        assertNotNull(vo);
        assertEquals(Integer.valueOf(9), vo.getTable_id());
    }

    /** 库中已无此行时不给旧值，避免记出一条并不存在的旧内容 */
    @Test
    void updateBefore_returnsNothingWhenRowMissing() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleEntity());
        when(dictTypeMapper.selectById(9L)).thenReturn(null);

        assertNull(strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap)));
    }

    /** 删除语句传的是主键而不是实体，这条路径要能认出主键并回查整行 */
    @Test
    void delete_readsLongPrimaryKey() {
        when(dictTypeMapper.selectById(any())).thenReturn(sampleEntity());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByDelete(boundSqlCarrying(9L));

        assertNotNull(vo);
        assertEquals("sys_delete_type", vo.getOrder_code());
    }

    /**
     * 实体注解必须指向真实存在的组件类。
     *
     * 注解里存的是类名字符串，写错了编译期发现不了，运行时只是没有记录，页面上看不出异常。
     * 因此这里按注解给出的类名加载类，并要求它是 Spring 组件，否则拦截器取不到实例。
     */
    @Test
    void annotation_pointsToExistingComponent() throws ClassNotFoundException {
        DataChangeEntityAnnotation annotation = SDictTypeEntity.class.getAnnotation(DataChangeEntityAnnotation.class);
        assertNotNull(annotation);
        assertEquals("字典类型表", annotation.value());
        Class<?> strategyClass = Class.forName(annotation.type());
        assertNotNull(strategyClass.getAnnotation(Service.class));
    }

    /** 实体编码为空时单号就是空，页面按单号搜索会落空，这是记录里允许的缺省值 */
    @Test
    void orderCode_staysEmptyWhenEntityCodeMissing() {
        SDictTypeEntity withoutCode = new SDictTypeEntity();
        withoutCode.setId(9L);

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(withoutCode));

        assertNotNull(vo);
        assertNull(vo.getOrder_code());
    }
}
