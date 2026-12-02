package com.wedding.guestbook.character;

import java.util.Arrays;
import java.util.Locale;

import com.wedding.guestbook.common.ApiException;

/**
 * 사진 없이 고르는 기본 캐릭터. AI 를 거치지 않아 대기 시간과 비용이 없다.
 * AI 생성이 실패했을 때의 대안으로도 쓴다.
 *
 * <p>그림은 src/main/resources/presets/{id}/ 에 있고, 서버가 켜질 때 PresetAssets 가 저장소에 올린다.
 */
public enum CharacterPreset {

	FEMALE("여자"),
	MALE("남자");

	private final String label;

	CharacterPreset(String label) {
		this.label = label;
	}

	/** API 와 저장소 경로에 쓰는 이름: female, male */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String label() {
		return label;
	}

	/** 정지 이미지 (선택 화면, 완료 화면) */
	public String imageKey() {
		return "presets/%s/character.png".formatted(id());
	}

	/** 4열 x 3행 걷기 스프라이트시트 */
	public String spriteKey() {
		return "presets/%s/sprite.png".formatted(id());
	}

	public static CharacterPreset from(String value) {
		return Arrays.stream(values())
				.filter(p -> p.id().equalsIgnoreCase(value == null ? "" : value.strip()))
				.findFirst()
				.orElseThrow(() -> ApiException.badRequest("INVALID_PRESET", "기본 캐릭터를 골라 주세요."));
	}
}
