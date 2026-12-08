package com.wedding.guestbook.generation.gemini;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.MediaType;

import com.wedding.guestbook.generation.AiUnavailableException;
import org.springframework.web.client.RestClient;

import com.wedding.guestbook.config.AppProperties;

/**
 * Gemini(Nano Banana) interactions API 로 그림 한 장 받기. 후보 생성기와 걷기 생성기가 같이 쓴다.
 *
 * <p>POST /v1beta/interactions — 텍스트 프롬프트와 그림들을 input 배열로 보내면
 * 응답의 steps[].content[] 에 base64 그림이 담겨 온다.
 * HTTP 오류(429, 5xx 등)는 그대로 올려서 워커가 재시도하게 한다.
 */
public class GeminiClient {

	/** 다시 해도 소용없는 응답: 402 선불 크레딧 소진, 401 키 잘못됨, 403 권한 없음 */
	private static final java.util.Set<Integer> UNAVAILABLE_STATUSES = java.util.Set.of(401, 402, 403);

	/** 보낼 그림 한 장. 프롬프트가 "IMAGE 1, IMAGE 2 …" 로 부르므로 순서가 곧 역할이다 */
	public record Image(String mimeType, byte[] data) {
	}

	private final RestClient http;
	private final AppProperties.Gemini props;

	/** @param http 기본 주소(https://generativelanguage.googleapis.com)와 타임아웃이 설정된 클라이언트 */
	public GeminiClient(RestClient http, AppProperties.Gemini props) {
		if (props.apiKey() == null || props.apiKey().isBlank()) {
			throw new IllegalStateException("Gemini 생성기를 쓰려면 GEMINI_API_KEY 가 필요합니다");
		}
		this.http = http;
		this.props = props;
	}

	/**
	 * @param aspectRatio 예: "1:1", "3:2"
	 * @param imageSize   "1K" | "2K"
	 * @return 응답의 마지막 그림. 오류 없이 글만 오면(대부분 안전 정책 거절) 비어 있다 — 어떻게 볼지는 부른 쪽이 정한다
	 */
	public Optional<byte[]> generateImage(String prompt, List<Image> images, String aspectRatio, String imageSize) {
		List<Map<String, Object>> input = new ArrayList<>();
		input.add(Map.of("type", "text", "text", prompt));
		for (Image image : images) {
			input.add(Map.of("type", "image", "mime_type", image.mimeType(),
					"data", Base64.getEncoder().encodeToString(image.data())));
		}
		Map<String, Object> body = Map.of(
				"model", props.model(),
				"input", input,
				"response_format", Map.of(
						"type", "image",
						"mime_type", "image/jpeg", // API 가 JPEG 만 받는다 (png 는 400). 얼룩은 후처리의 색 거리 허용치가 흡수한다
						"aspect_ratio", aspectRatio,
						"image_size", imageSize));

		InteractionResponse response = http.post()
				.uri("/v1beta/interactions")
				.header("x-goog-api-key", props.apiKey())
				.header("Api-Revision", props.apiRevision())
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.retrieve()
				// 크레딧 소진(402)·키/권한 문제(401, 403)는 다시 해도 소용없다 → 워커가 재시도하지 않고 하객 횟수도 깎지 않게 따로 알린다.
				// 응답 본문은 담지 않는다 (상태 코드면 충분하고, 오류 기록이 길어지지 않게)
				.onStatus(status -> UNAVAILABLE_STATUSES.contains(status.value()), (request, errorResponse) -> {
					throw new AiUnavailableException(errorResponse.getStatusCode().value());
				})
				.body(InteractionResponse.class);

		return lastImage(response).map(Base64.getDecoder()::decode);
	}

	private static Optional<String> lastImage(InteractionResponse response) {
		String found = null;
		if (response != null && response.steps() != null) {
			for (InteractionResponse.Step step : response.steps()) {
				if (step.content() == null) {
					continue;
				}
				for (InteractionResponse.Content content : step.content()) {
					if ("image".equals(content.type()) && content.data() != null) {
						found = content.data();
					}
				}
			}
		}
		return Optional.ofNullable(found);
	}

	/** 파일 앞부분(매직 넘버)으로 형식을 알아낸다. 후보 원본은 JPEG, 원본이 없는 예전 후보는 PNG */
	public static String mimeTypeOf(byte[] image) {
		if (image.length >= 3 && (image[0] & 0xFF) == 0xFF && (image[1] & 0xFF) == 0xD8 && (image[2] & 0xFF) == 0xFF) {
			return "image/jpeg";
		}
		if (image.length >= 12 && image[0] == 'R' && image[1] == 'I' && image[8] == 'W' && image[9] == 'E') {
			return "image/webp";
		}
		return "image/png";
	}
}
