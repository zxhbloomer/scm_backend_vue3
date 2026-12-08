package com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict;

import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictTypeEntity;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.SDataChangeLogDetailVo;
import com.xinyirun.scm.common.annotations.DataChangeEntityAnnotation;
import com.xinyirun.scm.core.system.mapper.master.user.MStaffMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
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
 * 字典数据表变更记录的取值测试。
 *
 * 与字典类型表相比多一处容易出错的地方：单号取的是所属字典类型的编码，不是条目自己的编码。
 * 两个编码如果取同一个字符串，测试就分不出对错，所以这里特意让两者取不同值。
 * 其余守住的事情与类型表一致：三条写入路径都能取到内容、批量与单条参数包装都认、注解指向真实组件。
 *
 * 用例只测本类的取值，不启动 Spring，也不连数据库。
 */
class DataChangeStrategySDictDataEntityServiceImplTest {

    private DataChangeStrategySDictDataEntityServiceImpl strategy;
    private SDictDataMapper dictDataMapper;
    private SDictTypeMapper dictTypeMapper;

    @BeforeEach
    void setUp() {
        strategy = new DataChangeStrategySDictDataEntityServiceImpl();
        dictDataMapper = mock(SDictDataMapper.class);
        dictTypeMapper = mock(SDictTypeMapper.class);
        strategy.dictDataMapper = dictDataMapper;
        strategy.dictTypeMapper = dictTypeMapper;
        strategy.staffMapper = mock(MStaffMapper.class);
    }

    /** 构造一个只带参数对象的绑定语句，模拟 MyBatis 交给策略类的入参 */
    private BoundSql boundSqlCarrying(Object parameter) {
        BoundSql boundSql = mock(BoundSql.class);
        when(boundSql.getParameterObject()).thenReturn(parameter);
        return boundSql;
    }

    /** 一条字典数据条目，挂在外键为 9 的字典类型下 */
    private SDictDataEntity sampleData() {
        SDictDataEntity entity = new SDictDataEntity();
        entity.setId(7L);
        entity.setDict_type_id(9L);
        entity.setCode("data_own_code");
        entity.setLabel("物理删除");
        return entity;
    }

    /** 条目所属的字典类型，编码与条目编码刻意不同，避免断言把两者混为一谈 */
    private SDictTypeEntity ownerType() {
        SDictTypeEntity entity = new SDictTypeEntity();
        entity.setId(9L);
        entity.setCode("type_own_code");
        return entity;
    }

    /** 新增时入参就是实体，单号应取所属类型的编码而不是条目自己的编码 */
    @Test
    void insert_takesValuesFromPassedEntityAndOwnerType() {
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData()));

        assertNotNull(vo);
        assertEquals(Integer.valueOf(7), vo.getTable_id());
        assertEquals("type_own_code", vo.getOrder_code());
        assertEquals(SDictDataEntity.class.getName(), vo.getEntity_name());
    }

    /** 列清单来自实体注解，标签少一个页面上就少一列中文名，因此把数量钉住 */
    @Test
    void insert_collectsElevenLabelledColumns() {
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData()));

        assertNotNull(vo.getTableColumns());
        assertEquals(11, vo.getTableColumns().getColumns().size());
        assertEquals("s_dict_data", vo.getTableColumns().getTable_name());
    }

    /** 所属类型已被删除时单号留空，页面仍能看到这条变更，只是按单号搜不到 */
    @Test
    void orderCode_staysEmptyWhenOwnerTypeMissing() {
        when(dictTypeMapper.selectById(9L)).thenReturn(null);

        assertNull(strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData())).getOrder_code());
    }

    /** 批量修改把实体放在 et 键里，这条路径不认就会整批没有记录，排序调整正是走这条路径 */
    @Test
    void updateBefore_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleData());
        when(dictDataMapper.selectById(7L)).thenReturn(sampleData());
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap));

        assertNotNull(vo);
        assertEquals("type_own_code", vo.getOrder_code());
    }

    /** 修改后取入参实体，不查库，因此这里不设查询返回值也能拿到内容 */
    @Test
    void updateAfter_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleData());
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        assertNotNull(strategy.getDataChangeVoByUpdateAfter(boundSqlCarrying(paramMap)));
    }

    /** 库中已无此行时不给旧值，避免记出一条并不存在的旧内容 */
    @Test
    void updateBefore_returnsNothingWhenRowMissing() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleData());
        when(dictDataMapper.selectById(7L)).thenReturn(null);

        assertNull(strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap)));
    }

    /** 删除语句传的是主键，这条路径要能认出主键并回查整行 */
    @Test
    void delete_readsLongPrimaryKey() {
        when(dictDataMapper.selectById(any())).thenReturn(sampleData());
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByDelete(boundSqlCarrying(7L));

        assertNotNull(vo);
        assertEquals("type_own_code", vo.getOrder_code());
    }

    /**
     * 实体注解必须指向真实存在的组件类。
     *
     * 注解里存的是类名字符串，写错了编译期发现不了，运行时只是没有记录，页面上看不出异常。
     * 因此这里按注解给出的类名加载类，并要求它是 Spring 组件，否则拦截器取不到实例。
     */
    @Test
    void annotation_pointsToExistingComponent() throws ClassNotFoundException {
        DataChangeEntityAnnotation annotation = SDictDataEntity.class.getAnnotation(DataChangeEntityAnnotation.class);
        assertNotNull(annotation);
        assertEquals("字典数据表", annotation.value());
        Class<?> strategyClass = Class.forName(annotation.type());
        assertNotNull(strategyClass.getAnnotation(Service.class));
    }

    /** 按条目主键取单号时同样回所属类型，与新增修改删除走同一条取值规则 */
    @Test
    void getOrderCode_takesOwningTypeCode() {
        when(dictDataMapper.selectById(7L)).thenReturn(sampleData());
        when(dictTypeMapper.selectById(9L)).thenReturn(ownerType());

        assertEquals("type_own_code", strategy.getOrderCode(7));
    }
}
