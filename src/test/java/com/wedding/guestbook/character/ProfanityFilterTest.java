package com.wedding.guestbook.character;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 비속어 → 하트. 놓치는 것보다 멀쩡한 축하 말을 하트로 바꾸는 쪽이 더 나쁘다 */
class ProfanityFilterTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"씨발 좆같네 | ❤️❤️ ❤️같네", // 사용자가 정한 예
			"섹스 | ❤️❤️",
			"시발 결혼 축하해 | ❤️❤️ 결혼 축하해",
			"아시발 부럽다 | 아❤️❤️ 부럽다",
			"씨1발 축하 | ❤️❤️ 축하",
			"씨이이발 | ❤️❤️❤️❤️",
			"씨 발 부럽네 | ❤️ ❤️ 부럽네",
			"ㅅㅂ 축하 | ❤️❤️ 축하",
			"ㅂㅅ아 ㅈㄴ 축하해 | ❤️❤️아 ❤️❤️ 축하해",
			"ㅆㅂㅋㅋㅋ | ❤️❤️ㅋㅋㅋ",
			"존나 예쁘다 | ❤️❤️ 예쁘다",
			"병신아 잘살아 | ❤️❤️아 잘살아",
			"이 개새끼 행복해라 | 이 ❤️❤️❤️ 행복해라",
			"지랄 말고 잘살아 | ❤️❤️ 말고 잘살아",
			"FUCK you | ❤️❤️ you",
			"축하해 bitch! | 축하해 ❤️❤️❤️!",
	})
	void 비속어는_글자마다_하트로_바꾼다(String text, String expected) {
		assertThat(ProfanityFilter.mask(text)).isEqualTo(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"두 사람의 새로운 시발점을 축하해요", "시발역에서 만나", "다시 발전하는 부부가 되길", "다시발전하길", "역시발랄한 신부",
			"먼저 가보지 못해서 미안해", "잘 보지 않아도 예쁘다", "일찍 자지 말고 놀자", "우리 새끼 시집가네", "이 새끼 고양이 귀엽다", "새끼손가락 걸고 약속",
			"아저씨 발 조심하세요", "채송씨 발표 잘했어요", "에섹스 여행 축하", "쌍년도 커플", "곱씹어 볼수록 좋다", "미친 듯이 축하해", "3개년 계획",
			"고추장 비빔밥 먹자", "감 따먹자", "Essex", "sexy", "shiitake", "🎉 결혼 축하해 ❤️❤️❤️ ㅋㅋ ㅅㄱ", "ㅊㅋㅊㅋ",
			"우리 언니 결혼 최고로 축하해❤️❤️❤️ 형부도 우리 언니를 가지게 된 걸 축하하며 0촌 된 거 축하ㅋㅋ 하지만 언니는 내꺼 ㅅㄱ",
	})
	void 멀쩡한_말은_건드리지_않는다(String text) {
		assertThat(ProfanityFilter.mask(text)).isEqualTo(text);
	}

	@ParameterizedTest
	@ValueSource(strings = { "씨발", "ㅅㅂ", "좆", "fuck", "shit" })
	void 길이는_두_배를_넘지_않는다(String word) {
		// 하트(❤️)는 두 글자로 저장된다. 이름 칸은 10자 상한에 varchar(20), 메시지 칸은 50자 상한에 varchar(100) 이라 두 배까지만 들어간다
		String text = word.repeat(50 / word.length());
		assertThat(ProfanityFilter.mask(text).length()).isLessThanOrEqualTo(text.length() * 2);
	}
}
