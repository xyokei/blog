package app.liferecord.common.db;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** 只扫描带 @Mapper 的接口。所有 SQL 只使用 #{} 参数化。 */
@Configuration(proxyBeanMethods = false)
@MapperScan(basePackages = "app.liferecord", annotationClass = Mapper.class)
public class MybatisPlusConfig {
}
