package com.wedding.guestbook.generation;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.generation.gemini.GeminiCandidateGenerator;
import com.wedding.guestbook.generation.gemini.GeminiClient;
import com.wedding.guestbook.generation.gemini.GeminiSpriteSheetGenerator;

/**
 * 단계별 생성기 고르기. .env 의 CANDIDATE_GENERATOR / SPRITE_GENERATOR 값만 바꾸면 된다.
 * 나머지 코드(워커, 후처리, 저장)는 CandidateGenerator / SpriteSheetGenerator 인터페이스만 안다.
 */
@Configuration
public class GenerationConfig {

	private static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com";

	@Bean
	CandidateGenerator candidateGenerator(AppProperties props, RestClient.Builder restClientBuilder) {
		return switch (props.generation().candidates()) {
			case "fake" -> new FakeImageGenerator();
			case "gemini" -> new GeminiCandidateGenerator(geminiHttp(props, restClientBuilder), props.generation().gemini(),
					resource(GeminiCandidateGenerator.BODY_TEMPLATE), resource(GeminiCandidateGenerator.STYLE_REFERENCE));
			default -> throw new IllegalStateException("알 수 없는 후보 생성기: " + props.generation().candidates());
		};
	}

	/**
	 * 후보 4장을 동시에 만들 때 쓴다 (CharacterGenerationProcessor).
	 * 가상 스레드: AI 응답을 기다리는 동안 OS 스레드를 붙잡지 않아서 "외부 API 대기" 작업에 적합하다.
	 */
	@Bean(destroyMethod = "close")
	ExecutorService generationExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	@Bean
	SpriteSheetGenerator spriteSheetGenerator(AppProperties props, RestClient.Builder restClientBuilder) {
		return switch (props.generation().sprite()) {
			case "fake" -> new FakeImageGenerator();
			case "gemini" -> new GeminiSpriteSheetGenerator(
					new GeminiClient(geminiHttp(props, restClientBuilder), props.generation().gemini()),
					resource(GeminiSpriteSheetGenerator.POSE_TEMPLATE));
			default -> throw new IllegalStateException("알 수 없는 스프라이트 생성기: " + props.generation().sprite());
		};
	}

	/** 이미지 생성은 수십 초 걸릴 수 있어서 읽기 타임아웃을 길게 */
	private static RestClient geminiHttp(AppProperties props, RestClient.Builder restClientBuilder) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
		requestFactory.setReadTimeout(props.generation().gemini().timeout());
		return restClientBuilder.clone().baseUrl(GEMINI_BASE_URL).requestFactory(requestFactory).build();
	}

	/** 생성 때 같이 보내는 참고 그림(몸통 템플릿, 그림체, 걷기 포즈). jar 안에 들어 있어서 배포 환경과 상관없이 읽힌다 */
	private static byte[] resource(String name) {
		try (var in = GenerationConfig.class.getClassLoader().getResourceAsStream(name)) {
			if (in == null) {
				throw new IllegalStateException("참고 그림이 없습니다: " + name);
			}
			return in.readAllBytes();
		}
		catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}
}
