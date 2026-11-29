package com.iot.platform.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 注意：TDengine 的 JdbcTemplate 由 TdEngineConfig 手工创建，与本配置中的 MySQL Mapper 互不干扰。 */
@Configuration
@MapperScan("com.iot.platform.mapper")
public class MybatisPlusConfig {

    /** 注册分页插件，否则 selectPage 会退化为无 LIMIT 全表查询。 */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
