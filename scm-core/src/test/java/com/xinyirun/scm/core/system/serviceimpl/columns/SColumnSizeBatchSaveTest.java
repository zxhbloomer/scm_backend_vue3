package com.xinyirun.scm.core.system.serviceimpl.columns;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.xinyirun.scm.bean.entity.sys.columns.SColumnSizeEntity;
import com.xinyirun.scm.bean.system.ao.result.UpdateResultAo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeBatchVo;
import com.xinyirun.scm.bean.system.vo.sys.columns.SColumnSizeVo;
import com.xinyirun.scm.common.exception.system.BusinessException;
import com.xinyirun.scm.core.system.mapper.sys.columns.SColumnSizeMapper;
import com.xinyirun.scm.core.system.serviceimpl.sys.columns.SColumnSizeServiceImpl;
import com.xinyirun.scm.core.system.utils.columns.ColumnsCacheKey;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 列宽整页重写的行为检查。
 *
 * <p>不起 Spring 容器：mapper 用替身，反射给 ServiceImpl 的字段赋值。写入不经过 Mapper 的 SQL，
 * 删除走 mapper.delete(条件)，插入走 saveBatch(实体列表, 500)，所以用 spy 把 saveBatch 换成替身。
 * 守四件事：先删后插、空列表只删不插、校验在写库之前、写入行的 type 为空且最小宽等于实际宽。
 */
class SColumnSizeBatchSaveTest {

    private static final String PAGE_CODE = "P00000035";
    private static final Long STAFF_ID = 9L;

    /** 批量插入的批大小，与实现里的常量一致 */
    private static final int SAVE_BATCH_SIZE = 500;

    static {
        // 条件构造器要把方法引用翻成列名，需要先登记实体的表字段信息；单元测试里没有加载 Mapper XML。
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        assistant.setCurrentNamespace("com.xinyirun.scm.core.system.mapper.sys.columns.SColumnSizeMapper");
        TableInfoHelper.initTableInfo(assistant, SColumnSizeEntity.class);
    }

    private SColumnSizeMapper mapper;
    private CacheManager cacheManager;
    private SColumnSizeServiceImpl service;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(SColumnSizeMapper.class);
        cacheManager = mock(CacheManager.class);
        service = newService();
    }

    /** 造一个替身服务：真实校验与流程，saveBatch 不真正写库。 */
    private SColumnSizeServiceImpl newService() throws Exception {
        SColumnSizeServiceImpl target = new SColumnSizeServiceImpl();
        setField(target, "mapper", mapper);
        setField(target, "cacheManager", cacheManager);
        SColumnSizeServiceImpl stub = spy(target);
        doReturn(true).when(stub).saveBatch(anyList(), anyInt());
        return stub;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = SColumnSizeServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private SColumnSizeVo item(String property, String label, Integer width) {
        SColumnSizeVo vo = new SColumnSizeVo();
        vo.setColumn_property(property);
        vo.setColumn_label(label);
        vo.setReal_width(width);
        vo.setColumn_index(3);
        return vo;
    }

    private SColumnSizeBatchVo batch(List<SColumnSizeVo> items) {
        return batch(STAFF_ID, items);
    }

    // 允许把 staff_id 置空，用于「未取到登录用户」的用例。
    private SColumnSizeBatchVo batch(Long staffId, List<SColumnSizeVo> items) {
        SColumnSizeBatchVo vo = new SColumnSizeBatchVo();
        vo.setPage_code(PAGE_CODE);
        vo.setStaff_id(staffId);
        vo.setItems(items);
        return vo;
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<List<SColumnSizeEntity>> captureSavedRows() {
        return ArgumentCaptor.forClass(List.class);
    }

    @Test
    void rewritesWholePageInOnePass() {
        UpdateResultAo<Boolean> result = service.savePageColumnSizeBatch(
            batch(Arrays.asList(item("code", "字典类型编码", 180), item("name", "字典类型名称", 220))));

        assertTrue(result.isSuccess());
        // 删除按页面与员工定位，不再按列逐条删
        ArgumentCaptor<Wrapper<SColumnSizeEntity>> deleteWrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).delete(deleteWrapper.capture());
        String where = deleteWrapper.getValue().getSqlSegment();
        assertTrue(where.contains("page_code"), "删除条件缺少页面编号：" + where);
        assertTrue(where.contains("staff_id"), "删除条件缺少员工号：" + where);

        ArgumentCaptor<List<SColumnSizeEntity>> captor = captureSavedRows();
        verify(service).saveBatch(captor.capture(), eq(SAVE_BATCH_SIZE));
        assertEquals(2, captor.getValue().size());
        SColumnSizeEntity first = captor.getValue().get(0);
        assertEquals(PAGE_CODE, first.getPage_code());
        assertEquals(STAFF_ID, first.getStaff_id());
        assertEquals("code", first.getColumn_property());
        assertEquals("字典类型编码", first.getColumn_label());
        assertEquals(3, first.getColumn_index());
        assertNull(first.getType(), "写入的 type 必须为空：这一页只保存一份宽度");
        assertEquals(180, first.getMin_width());
        assertEquals(first.getMin_width(), first.getReal_width(), "最小宽与实际宽必须同值");
    }

    @Test
    void emptyItemsOnlyDeletes() {
        service.savePageColumnSizeBatch(batch(Collections.emptyList()));
        verify(mapper).delete(any());
        verify(service, never()).saveBatch(anyList(), anyInt());
    }

    @Test
    void rejectsNullStaffId() {
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(null, null)));
        assertEquals("未取到登录用户，无法保存列宽", error.getMessage());
        verify(mapper, never()).delete(any());
    }

    @Test
    void nullItemsIsRejected() {
        // null 与 [] 不能等价：旧前端单条保存的请求体里没有 items 字段，
        // 反序列化后就是 null，若当空数组处理会把这一页这一员工的宽度静默删光。
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(null)));
        assertEquals("items 不能为空，清空请显式传空数组", error.getMessage());
        verify(mapper, never()).delete(any());
    }

    @Test
    void skipsNullElementInsideItems() {
        List<SColumnSizeVo> items = new ArrayList<>();
        items.add(null);
        items.add(item("code", "编码", 180));
        service.savePageColumnSizeBatch(batch(items));

        ArgumentCaptor<List<SColumnSizeEntity>> captor = captureSavedRows();
        verify(service).saveBatch(captor.capture(), eq(SAVE_BATCH_SIZE));
        assertEquals(1, captor.getValue().size());
    }

    @Test
    void rejectsBlankPageCode() {
        SColumnSizeBatchVo vo = batch(Collections.singletonList(item("code", "编码", 180)));
        vo.setPage_code("  ");
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(vo));
        assertEquals("page_code 不能为空", error.getMessage());
        verify(mapper, never()).delete(any());
    }

    @Test
    void rejectsMoreThanTwoHundredItems() {
        List<SColumnSizeVo> items = new ArrayList<>();
        for (int index = 0; index < 201; index++) {
            items.add(item("col" + index, "列" + index, 120));
        }
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(items)));
        assertEquals("一次最多保存 200 列宽度", error.getMessage());
        // 校验不通过时一行都不许动：既不能删旧宽度，也不能插新行
        verify(mapper, never()).delete(any());
        verify(service, never()).saveBatch(anyList(), anyInt());
    }

    @Test
    void rejectsWidthOutOfRange() {
        BusinessException low = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 59)))));
        assertEquals("第 1 列宽度必须在 60 到 600 之间", low.getMessage());
        BusinessException empty = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", null)))));
        assertEquals("第 1 列宽度必须在 60 到 600 之间", empty.getMessage());
        BusinessException high = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 601)))));
        assertEquals("第 1 列宽度必须在 60 到 600 之间", high.getMessage());
        verify(mapper, never()).delete(any());
        verify(service, never()).saveBatch(anyList(), anyInt());
    }

    @Test
    void rejectsItemWithoutAnyName() {
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item(null, null, 180)))));
        assertEquals("第 1 列缺少字段标识与列名", error.getMessage());
        verify(mapper, never()).delete(any());
        verify(service, never()).saveBatch(anyList(), anyInt());
    }

    @Test
    void rejectsAllNullItemsInsteadOfClearingPage() {
        // [null] 不是「清空」：跳过 null 后剩 0 条，若按空数组处理会静默删掉整页宽度，
        // 与 items 传 null 的护栏目的相反。
        List<SColumnSizeVo> nulls = new ArrayList<>();
        nulls.add(null);
        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(nulls)));
        assertEquals("items 不能为空，清空请显式传空数组", error.getMessage());
        verify(mapper, never()).delete(any());
        verify(service, never()).saveBatch(anyList(), anyInt());
    }

    @Test
    void readsBackNewWidthAfterWholePageRewrite() throws Exception {
        // 库里先有一份旧宽度：整页重写必须把它换掉，保存后立刻查询要读到新值。
        List<SColumnSizeVo> stored = new ArrayList<>();
        SColumnSizeVo old = new SColumnSizeVo();
        old.setColumn_property("code");
        old.setColumn_label("编码");
        old.setMin_width(100);
        old.setReal_width(100);
        stored.add(old);

        when(mapper.delete(any())).thenAnswer(invocation -> {
            int removed = stored.size();
            stored.clear();
            return removed;
        });
        doAnswer(invocation -> {
            List<SColumnSizeEntity> rows = invocation.getArgument(0);
            for (SColumnSizeEntity row : rows) {
                SColumnSizeVo vo = new SColumnSizeVo();
                vo.setColumn_property(row.getColumn_property());
                vo.setColumn_label(row.getColumn_label());
                vo.setMin_width(row.getMin_width());
                vo.setReal_width(row.getReal_width());
                stored.add(vo);
            }
            return true;
        }).when(service).saveBatch(anyList(), anyInt());
        when(mapper.getColumnSizeByPageAndStaff(any())).thenAnswer(invocation -> new ArrayList<>(stored));

        SColumnSizeBatchVo saveRequest = batch(Collections.singletonList(item("code", "编码", 240)));
        saveRequest.setCache_key(ColumnsCacheKey.of(PAGE_CODE, STAFF_ID));
        service.savePageColumnSizeBatch(saveRequest);

        // 缓存键是否一致由 cacheAnnotationsReadTheControllerBuiltCacheKey 单独把关，这里只覆盖库里的新旧替换。
        SColumnSizeVo queryRequest = new SColumnSizeVo();
        queryRequest.setPage_code(PAGE_CODE);
        queryRequest.setStaff_id(STAFF_ID);
        queryRequest.setCache_key(ColumnsCacheKey.of(queryRequest.getPage_code(), queryRequest.getStaff_id()));

        List<SColumnSizeVo> afterSave = service.getData(queryRequest);
        assertEquals(1, afterSave.size());
        assertEquals(240, afterSave.get(0).getReal_width());

        // 顺序反了会与旧行并存，读回变成两行。
        InOrder inOrder = inOrder(mapper, service);
        inOrder.verify(mapper).delete(any());
        inOrder.verify(service).saveBatch(anyList(), anyInt());
    }

    @Test
    void trimsPageCodeOnQueryAndDelete() throws Exception {
        // 带空白的页面编号必须先去掉空白再进库，否则查不到、也删不掉已存的宽度
        SColumnSizeVo queryRequest = new SColumnSizeVo();
        queryRequest.setPage_code("  " + PAGE_CODE + "  ");
        queryRequest.setStaff_id(STAFF_ID);
        when(mapper.getColumnSizeByPageAndStaff(any())).thenReturn(Collections.emptyList());
        service.getData(queryRequest);

        ArgumentCaptor<SColumnSizeVo> queryCaptor = ArgumentCaptor.forClass(SColumnSizeVo.class);
        verify(mapper).getColumnSizeByPageAndStaff(queryCaptor.capture());
        assertEquals(PAGE_CODE, queryCaptor.getValue().getPage_code());

        SColumnSizeVo deleteRequest = new SColumnSizeVo();
        deleteRequest.setPage_code(" " + PAGE_CODE + " ");
        deleteRequest.setStaff_id(STAFF_ID);
        service.deleteColumnsSize(deleteRequest);

        ArgumentCaptor<Wrapper<SColumnSizeEntity>> deleteCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).delete(deleteCaptor.capture());
        @SuppressWarnings("unchecked")
        AbstractWrapper<SColumnSizeEntity, String, ?> wrapper =
            (AbstractWrapper<SColumnSizeEntity, String, ?>) deleteCaptor.getValue();
        // 条件值在生成 SQL 片段时才放进参数表，先取片段再断言值。
        // 片段形如 " WHERE (page_code = #{ew.paramNameValuePairs.MPGENVAL1} AND staff_id = #{...})"，
        // 数 "= #{" 的个数就是条件个数，确认没有多删条件。
        String segment = wrapper.getSqlSegment();
        assertEquals(2, segment.split("= #\\{", -1).length - 1, "删除条件应只有页面编号与员工号两项：" + segment);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(PAGE_CODE),
            "删除条件里的页面编号没去空白：" + wrapper.getParamNameValuePairs());
        assertTrue(wrapper.getParamNameValuePairs().containsValue(STAFF_ID),
            "删除条件里缺员工号：" + wrapper.getParamNameValuePairs());
    }

    @Test
    void reportsColumnCountLimitBeforeCheckingNames() {
        List<SColumnSizeVo> items = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            items.add(item("col" + i, "列" + i, 100));
        }
        // 第 201 条既缺名称又让总条数过线：条数判断在逐项校验之前，应报条数上限。
        items.add(item(null, null, 100));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(items)));
        assertEquals("一次最多保存 200 列宽度", exception.getMessage());
    }

    @Test
    void reportsWidthProblemBeforeMissingNameForSameItem() {
        // 同一项既缺名称又宽度越界时，先报宽度。
        BusinessException exception = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item(null, null, 999)))));
        assertTrue(exception.getMessage().contains("宽度必须在 60 到 600 之间"),
            "实际文案：" + exception.getMessage());
    }

    @Test
    void clearsWholeCacheRegionAgainWhenSaveFails() {
        doThrow(new RuntimeException("save failed")).when(service).saveBatch(anyList(), anyInt());
        Cache cache = mock(Cache.class);
        when(cacheManager.getCache(any())).thenReturn(cache);

        assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 180)))));

        // 注解上的清理在事务回滚时不一定执行，写入失败后必须整区再清一次，随后抛 BusinessException。
        // 单元测试没有 Spring 代理，@Transactional 不生效，回滚本身由事务边界保证，这里只验证清缓存与异常类型。
        verify(cache).clear();
    }

    @Test
    void cacheAnnotationsReadTheControllerBuiltCacheKey() throws Exception {
        // 键只在 Controller 一处拼（ColumnsCacheKey.of），Service 的三处注解必须读同一个 cache_key 字段；
        // 一旦有人把键改成别的写法，查询写进去的键与清理用的键就对不上，保存后刷新仍读到旧宽度。
        for (String methodName : new String[]{"getData", "deleteColumnsSize"}) {
            String key = cacheKeyOf(methodName, SColumnSizeVo.class);
            assertTrue(key.contains("'::'"), methodName + " 的键缺少双冒号分隔：" + key);
            assertTrue(key.contains("#searchCondition.cache_key"),
                methodName + " 的键没有读 Vo 的 cache_key：" + key);
        }
        String saveKey = cacheKeyOf("savePageColumnSizeBatch", SColumnSizeBatchVo.class);
        assertTrue(saveKey.contains("'::'"), "保存的键缺少双冒号分隔：" + saveKey);
        assertTrue(saveKey.contains("#batch.cache_key"), "保存的键没有读 Vo 的 cache_key：" + saveKey);
    }

    private static String cacheKeyOf(String methodName, Class<?> parameterType) throws Exception {
        Method method = SColumnSizeServiceImpl.class.getMethod(methodName, parameterType);
        for (Annotation annotation : method.getAnnotations()) {
            String annotationName = annotation.annotationType().getName();
            if ("org.springframework.cache.annotation.Cacheable".equals(annotationName)
                || "org.springframework.cache.annotation.CacheEvict".equals(annotationName)) {
                return String.valueOf(annotation.annotationType().getMethod("key").invoke(annotation));
            }
        }
        throw new AssertionError("方法上没有缓存注解：" + methodName);
    }

    @Test
    void returnsFixedMessageAndKeepsOriginalCause() throws Exception {
        when(cacheManager.getCache(any())).thenReturn(mock(Cache.class));
        RuntimeException deleteFailed = new RuntimeException("库连接中断");
        // 用 doThrow 而不是 when(...).thenThrow，重复打桩时不会先把上一次的异常抛给自己
        doThrow(deleteFailed).when(mapper).delete(any());

        BusinessException withMessage = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 180)))));
        assertEquals("列宽保存失败", withMessage.getMessage());
        assertSame(deleteFailed, withMessage.getCause(), "原始异常要挂在 cause 上，否则日志里看不到真实堆栈");

        RuntimeException saveFailed = new RuntimeException();
        doReturn(0).when(mapper).delete(any());
        doThrow(saveFailed).when(service).saveBatch(anyList(), anyInt());
        BusinessException withoutReason = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 180)))));
        assertEquals("列宽保存失败", withoutReason.getMessage());
        assertSame(saveFailed, withoutReason.getCause());
    }

    @Test
    void reportsFailureWhenSaveBatchReturnsFalse() {
        // saveBatch 返回 false 说明这批没写进去，不能当成功返回，否则前端提示成功、库里却没有宽度。
        doReturn(false).when(service).saveBatch(anyList(), anyInt());
        Cache cache = mock(Cache.class);
        when(cacheManager.getCache(any())).thenReturn(cache);

        BusinessException error = assertThrows(BusinessException.class,
            () -> service.savePageColumnSizeBatch(batch(Collections.singletonList(item("code", "编码", 180)))));

        assertEquals("列宽保存失败", error.getMessage());
        verify(cache).clear();
    }

    @Test
    void ignoresClientSuppliedTypeMinWidthAndCacheKey() {
        // 前端可能把整行记录原样回传：type、min_width、cache_key 都不是客户端能决定的值。
        // 写库只认宽度与名称，type 留空、最小宽跟实际宽同值，实体上也没有 cache_key 字段。
        SColumnSizeVo received = item("code", "编码", 180);
        received.setType("x");
        received.setMin_width(1);
        received.setCache_key("伪造");
        service.savePageColumnSizeBatch(batch(Collections.singletonList(received)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SColumnSizeEntity>> captor = ArgumentCaptor.forClass(List.class);
        verify(service).saveBatch(captor.capture(), eq(SAVE_BATCH_SIZE));
        SColumnSizeEntity row = captor.getValue().get(0);
        assertNull(row.getType(), "type 交给数据库写空，不接受客户端传值");
        assertEquals(row.getReal_width(), row.getMin_width(), "最小宽要等于实际宽");
        assertEquals(180, row.getReal_width());
        assertTrue(Arrays.stream(SColumnSizeEntity.class.getDeclaredFields())
            .noneMatch(field -> "cache_key".equals(field.getName())),
            "实体上没有 cache_key 字段，键只在缓存注解里拼");
    }
}
