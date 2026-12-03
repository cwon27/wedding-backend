package com.wedding.guestbook.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.wedding.guestbook.device.DeviceIdFilter;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

	private final AppProperties props;

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/**")
				.allowedOrigins(props.cors().allowedOrigins().toArray(String[]::new))
				.allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE")
				.allowCredentials(true) // 기기 ID 쿠키를 주고받기 위해 필요
				.exposedHeaders(DeviceIdFilter.HEADER); // 다른 주소에서 불러도 하객 화면이 기기 ID 사본을 읽을 수 있게
	}
}
