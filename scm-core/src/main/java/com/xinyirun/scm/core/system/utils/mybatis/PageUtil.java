package com.xinyirun.scm.core.system.utils.mybatis;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xinyirun.scm.common.utils.string.StringUtils;

import java.util.regex.Pattern;

/**
 * @author zxh
 * @date 2019-07-30
 */
public class PageUtil {

    /**
     * 排序字段名只放行字母、数字与下划线，挡掉借排序参数拼 SQL 的写法
     */
    private static final Pattern SORT_FIELD_PATTERN = Pattern.compile("^[A-Za-z0-9_]+$");

    /**
     * page排序
     * @param sortCondition 排序表达式，短横线开头表示降序，例如 -u_time
     * @param <T>
     * @return
     */
    public static <T> void setSort(Page page , String sortCondition) {
        if (StringUtils.isNotEmpty(sortCondition)) {
            boolean desc = sortCondition.startsWith("-");
            String field = desc ? sortCondition.substring(1) : sortCondition;
            // 字段名会直接拼进 ORDER BY，格式不对就不加排序，按默认顺序返回
            if (!SORT_FIELD_PATTERN.matcher(field).matches()) {
                return;
            }
            if (desc) {
                // 此为降序
                page.addOrder(OrderItem.desc(field));
            } else {
                // 此为升序
                page.addOrder(OrderItem.asc(field));
            }
        }
    }

//
//    /**
//     * page排序
//     * @param entityBeanClassName
//     * @param sortCondition
//     * @param <T>
//     * @return
//     * @throws IllegalAccessException
//     * @throws InstantiationException
//     */
//    @Deprecated
//    public static <T> void setSort(Page page , Class<T> entityBeanClassName, String sortCondition)
//        throws IllegalAccessException, InstantiationException {
//        BaseBean<T> be = (BaseBean<T>) entityBeanClassName.newInstance();
//        if (StringUtil.isNotEmpty(sortCondition)) {
//            if (sortCondition.startsWith("-")) {
//                // 此为降序
//                page.addOrder(OrderItem.desc(be.getProperty2Columnn(sortCondition.substring(1))));
//            } else {
//                // 此为升序
//                page.addOrder(OrderItem.asc(be.getProperty2Columnn(sortCondition)));
//            }
//        }
//    }
}
