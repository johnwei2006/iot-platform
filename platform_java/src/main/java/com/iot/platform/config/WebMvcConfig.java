package com.iot.platform.config;

import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.RoleInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：注册 RBAC 拦截器与 CORS。
 * 认证（JwtFilter）在前，授权（RoleInterceptor）在后；
 * /api/auth/** 由 JwtFilter 白名单放行，无需角色。
 * CORS：H5 绑定页（auth-service 静态页）跨服务调用绑定 API；凭据模式为 omit，允许通配 Origin。
 *
 * <p>RoleInterceptor 不是 Spring bean（避免 @WebMvcTest 切片缺 bean），这里用 ObjectProvider
 * 注入权限点判定器：切片测试没有该 bean 时传 null，运行时正常装配；
 * 判定器缺失时 @RequirePerm 接口按拒绝处理（fail-closed）。</p>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final RoleInterceptor roleInterceptor;

    @Value("${app.firmware.dir:/opt/iot-platform/firmware}")
    private String firmwareDir;

    public WebMvcConfig(ObjectProvider<AdminPermChecker> permCheckerProvider) {
        this.roleInterceptor = new RoleInterceptor(permCheckerProvider.getIfAvailable());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(roleInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/firmware/**")
                .addResourceLocations("file:" + firmwareDir + "/");
    }
}
