package com.xinyirun.scm.core.system.utils.columns;

/**
 * 列宽缓存的键。
 *
 * <p>查询、保存、删除三个接口都从这里取键。拼法散在各处时，只要有一处多一个冒号或漏掉一段，
 * 保存后的清理动作就删不到查询时写进去的那份缓存，页面刷新后仍显示旧宽度；收在一个静态方法里，
 * 以后调整也只有这一个地方会动。
 */
public final class ColumnsCacheKey {

    private ColumnsCacheKey() {
    }

    /**
     * 按页面编号与员工号拼缓存键。
     *
     * <p>类型不进键：读接口只取 type 为空的那批行，同一页同一员工只有一份宽度。
     *
     * @param pageCode 页面编号，前后空白会被去掉
     * @param staffId  员工号；为空时只用页面编号
     * @return 缓存键；页面编号为空时返回 null，表示这次请求不进缓存
     */
    public static String of(String pageCode, Long staffId) {
        if (pageCode == null) {
            return null;
        }
        String trimmedPageCode = pageCode.trim();
        if (trimmedPageCode.isEmpty()) {
            return null;
        }
        return staffId == null ? trimmedPageCode : trimmedPageCode + ":" + staffId;
    }
}
