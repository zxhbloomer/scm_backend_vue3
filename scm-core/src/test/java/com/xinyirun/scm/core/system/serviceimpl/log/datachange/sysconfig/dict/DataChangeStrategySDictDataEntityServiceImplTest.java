package com.xinyirun.scm.core.system.serviceimpl.log.datachange.sysconfig.dict;

import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.xinyirun.scm.bean.entity.sys.config.dict.SDictDataEntity;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.SDataChangeLogDetailVo;
import com.xinyirun.scm.bean.system.vo.sys.log.datachange.annotationutil.SDataChangeColumnVo;
import com.xinyirun.scm.common.annotations.DataChangeEntityAnnotation;
import com.xinyirun.scm.core.system.mapper.master.user.MStaffMapper;
import com.xinyirun.scm.core.system.mapper.sys.config.dict.SDictDataMapper;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.mapping.BoundSql;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 字典数据表变更记录的取值测试。
 *
 * 单号取条目本行的编码：字典键值的 code 已由编码管理表逐行取号，一行一个单号，
 * 页面上按单号就能定位到具体这一条，不再回查所属字典类型。
 * 其余守住的事情与类型表一致：四条写入路径都能取到内容、批量与单条参数包装都认、注解指向真实组件。
 *
 * 用例只测本类的取值，不启动 Spring，也不连数据库。
 */
class DataChangeStrategySDictDataEntityServiceImplTest {

    private DataChangeStrategySDictDataEntityServiceImpl strategy;
    private SDictDataMapper dictDataMapper;

    @BeforeEach
    void setUp() {
        strategy = new DataChangeStrategySDictDataEntityServiceImpl();
        dictDataMapper = mock(SDictDataMapper.class);
        strategy.dictDataMapper = dictDataMapper;
        strategy.staffMapper = mock(MStaffMapper.class);
    }

    /** 构造一个只带参数对象的绑定语句，模拟 MyBatis 交给策略类的入参 */
    private BoundSql boundSqlCarrying(Object parameter) {
        BoundSql boundSql = mock(BoundSql.class);
        when(boundSql.getParameterObject()).thenReturn(parameter);
        return boundSql;
    }

    /** 一条字典数据条目，本行的编码就是变更记录的单号 */
    private SDictDataEntity sampleData() {
        SDictDataEntity entity = new SDictDataEntity();
        entity.setId(7L);
        entity.setDict_type_id(9L);
        entity.setCode("data_own_code");
        entity.setLabel("物理删除");
        return entity;
    }

    /** 新增时入参就是实体，单号取本行的编码 */
    @Test
    void insert_takesValuesFromPassedEntityAndOwnerType() {
        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData()));

        assertNotNull(vo);
        assertEquals(Integer.valueOf(7), vo.getTable_id());
        assertEquals("data_own_code", vo.getOrder_code());
        assertEquals(SDictDataEntity.class.getName(), vo.getEntity_name());
    }

    /** 列清单来自实体注解，标签少一个页面上就少一列中文名，因此把数量钉住 */
    @Test
    void insert_collectsTwelveLabelledColumns() {
        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData()));

        assertNotNull(vo.getTableColumns());
        assertEquals(12, vo.getTableColumns().getColumns().size());
        assertEquals("s_dict_data", vo.getTableColumns().getTable_name());

        List<SDataChangeColumnVo> columns = vo.getTableColumns().getColumns();
        assertEquals("编码流水号", columns.stream().filter(c -> "code".equals(c.getClm_name())).findFirst().orElseThrow().getClm_label());
        assertEquals("字典编码", columns.stream().filter(c -> "dict_type_code".equals(c.getClm_name())).findFirst().orElseThrow().getClm_label());
        assertEquals(1L, columns.stream().filter(c -> "字典编码".equals(c.getClm_label())).count());
    }

    /** 单号取本行编码，新增路径同样如此 */
    @Test
    void orderCode_takesOwnRowCode() {
        assertEquals("data_own_code", strategy.getDataChangeVoByInsert(boundSqlCarrying(sampleData())).getOrder_code());
    }

    /** 批量修改把实体放在 et 键里，这条路径不认就会整批没有记录，排序调整正是走这条路径 */
    @Test
    void updateBefore_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleData());
        when(dictDataMapper.selectById(7L)).thenReturn(sampleData());

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByUpdateBefore(boundSqlCarrying(paramMap));

        assertNotNull(vo);
        assertEquals("data_own_code", vo.getOrder_code());
    }

    /** 修改后取入参实体，不查库，因此这里不设查询返回值也能拿到内容 */
    @Test
    void updateAfter_readsEntityUnderEtKey() {
        MapperMethod.ParamMap<Object> paramMap = new MapperMethod.ParamMap<>();
        paramMap.put(Constants.ENTITY, sampleData());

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

        SDataChangeLogDetailVo vo = strategy.getDataChangeVoByDelete(boundSqlCarrying(7L));

        assertNotNull(vo);
        assertEquals("data_own_code", vo.getOrder_code());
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

    /** 按条目主键取单号时同样取本行编码，与新增修改删除走同一条取值规则 */
    @Test
    void getOrderCode_takesOwnRowCode() {
        when(dictDataMapper.selectById(7L)).thenReturn(sampleData());

        assertEquals("data_own_code", strategy.getOrderCode(7));
    }
}
