package com.xiaoyuezhu.app.data.db

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 迁移元数据测试（纯 JVM，不执行 SQLite）。
 *
 * 真实 2→3 数据迁移依赖 Android SQLite，需 instrumentation/真机验证；
 * 这里锁定迁移版本对，防止误配（DB version=3 必须配 MIGRATION_2_3）。
 */
class MigrationsTest {

    @Test
    fun `migration 2 to 3 pairs with database version 3`() {
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
    }
}
