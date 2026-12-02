package com.wedding.guestbook.admin;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.wedding.guestbook.config.AppProperties;

@Configuration
public class AdminConfig {

	@Bean
	FilterRegistrationBean<AdminTokenFilter> adminTokenFilter(AppProperties props) {
		FilterRegistrationBean<AdminTokenFilter> registration = new FilterRegistrationBean<>(new AdminTokenFilter(props.admin().token()));
		registration.addUrlPatterns("/api/admin/*");
		return registration;
	}
}
