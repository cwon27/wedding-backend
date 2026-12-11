package com.wedding.guestbook.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 app.* 설정
 *
 * <p>characterCreation: 새 캐릭터 만들기 (.env 의 CHARACTER_CREATION). open 일 때만 열리고, 값이 없으면 닫힌다 — 운영에 넣는 걸 잊어도 AI 비용이 새지 않게.
 * 예식 당일에도 닫는다 (CharacterService.create)
 */
@ConfigurationProperties("app")
public record AppProperties(
		Cors cors,
		Device device,
		Admin admin,
		Generation generation,
		Retention retention,
		Storage storage,
		String characterCreation) {

	/**
	 * @param type local(./storage 폴더, /files/** 로 내려줌) | r2(Cloudflare R2)
	 */
	public record Storage(String type, R2 r2) {
	}

	/**
	 * @param endpoint     S3 호환 주소 https://{계정ID}.r2.cloudflarestorage.com
	 * @param publicBucket 화면에 보여 주는 그림 (캐릭터, 걷기 시트, 웨딩 사진). publicUrl 로 공개된다
	 * @param privateBucket 원본 사진, AI 원본 ("private/" 로 시작하는 키). 공개 주소가 없다
	 * @param publicUrl    공개 버킷의 주소 (개발: r2.dev, 운영: 커스텀 도메인)
	 */
	public record R2(String endpoint, String accessKeyId, String secretAccessKey,
			String publicBucket, String privateBucket, String publicUrl) {
	}

	/** @param deleteAt 이 시각이 지나면 하객 캐릭터를 모두 지운다 (동의 문구의 보관 기간, RetentionCleanup) */
	public record Retention(java.time.OffsetDateTime deleteAt) {
	}

	/** @param token 관리자 화면이 X-Admin-Token 헤더로 보내야 하는 값 (.env 의 ADMIN_TOKEN). 비어 있으면 관리자 API 를 막는다 */
	public record Admin(String token) {
	}

	public record Cors(List<String> allowedOrigins) {
	}

	public record Device(String cookieName, Duration maxAge, boolean secure) {
	}

	/**
	 * @param candidates         1단계(사진 → 후보) 생성기: fake | gemini
	 * @param candidateCount     하객마다 만들 후보 수 (1 ~ 4). 1 이면 고르는 단계 없이 그 한 장을 쓴다. 한 장 늘 때마다 하객 1명에 약 $0.034
	 * @param sprite             2단계(후보 → 걷기 시트) 생성기: fake (PixelLab 예정)
	 * @param staleAfter         RUNNING 이 이 시간을 넘으면 서버가 꺼져 멈춘 작업으로 본다
	 * @param staleCheckInterval 멈춘 작업을 확인하는 간격
	 */
	public record Generation(String candidates, int candidateCount, String sprite, Duration workerDelay,
			Duration staleAfter, Duration staleCheckInterval, Gemini gemini) {

		public Generation {
			if (candidateCount < 1 || candidateCount > 4) {
				throw new IllegalStateException("CANDIDATE_COUNT 는 1 ~ 4 여야 합니다: " + candidateCount);
			}
		}
	}

	/**
	 * @param apiRevision Gemini interactions API 버전 헤더. 응답 형식이 이 날짜 기준으로 고정된다
	 */
	public record Gemini(String apiKey, String model, String apiRevision, Duration timeout) {
	}
}
