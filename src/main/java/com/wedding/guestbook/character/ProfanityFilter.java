package com.wedding.guestbook.character;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * 이름·축하 메시지의 비속어를 하트로 바꾼다 (한글은 한 글자에 하트 하나, 영어는 두 글자에 하나).
 * 예: "씨발 좆같네" → "❤️❤️ ❤️같네". 막지 않고 바꿔서 저장한다 — 왜 저장이 안 되는지 묻는 일이 없고, 축하 글이 그대로 예뻐진다.
 *
 * <p>놓치는 것보다 멀쩡한 축하 말을 하트로 바꾸는 쪽이 더 나쁘다. 그래서:
 * <ul>
 * <li>다른 말 속에 섞여 나오는 단어는 앞뒤 글자를 같이 본다: 시발점·시발역, 다시발전, 역시발랄, 에섹스, 쌍년도, 새끼 고양이
 * <li>평소 말과 구별할 수 없는 단어("보지 못해서", "자지 말고", "미친 듯이")는 넣지 않았다. 그런 글은 관리자가 보고 지운다
 * </ul>
 */
final class ProfanityFilter {

	private static final String HEART = "❤️";
	/** 글자 사이에 끼워 넣는 숫자·기호 (씨1발, 씨~발). 띄어쓰기는 "아저씨 발" 같은 멀쩡한 말이 많아 넣지 않는다 */
	private static final String GAP = "[0-9!.,*~^_\\-]*";
	/** 앞에 한글이 붙지 않음 */
	private static final String START = "(?<![가-힣])";

	private static final Pattern PROFANITY = Pattern.compile(String.join("|",
			// 씨발과 변형. "시" 로 시작하면 다시·역시·혹시 + 발… 과 시발점·시발역을 뺀다
			"씨+이*" + GAP + "[발팔빨벌펄](?!표|걸음|자국|레)",
			"(?<![다역혹택표접즉몹])시+이*" + GAP + "[발팔펄](?![점역전랄매표행견송급생명걸])",
			START + "씨 +발(?![가-힣])",
			START + "[씨시]바(?![가-힣])",
			"[씨시]부[랄럴]", "쓰발", START + "쉬[발펄]", "슈발(?!리)",
			// 성적인 말
			"(?<![에서들])섹스", "쎅스", "좆", "개보지", "개자지", "딸딸이", "창[녀년](?!월)",
			// 욕
			"존나", "병" + GAP + "신", "지" + GAP + "랄", "(?:개|씹|십|좆|썅)" + GAP + "새끼", "씹[새년할창]", "개씹",
			"[쌍썅][년놈](?!도)", "(?<![0-9가-힣])개[년놈](?![가-힣])", "썅", "미친[년놈]", "호로새끼", "후레자식", "니미럴", "느금마", "니애미", "엠창", "염병",
			// 초성
			"ㅅㅂ", "ㅆㅂ", "ㅆㅍ", "ㅂㅅ", "ㅄ", "ㅈㄴ", "ㅈㄹ", "ㅈ같",
			// 영어 (다른 단어의 일부면 아니다: Essex, shiitake)
			"(?i:(?<![a-z])(?:mother)?fuck(?:ing|er|ed)?(?![a-z]))", "(?i:(?<![a-z])(?:bull)?shit(?![a-z]))",
			"(?i:(?<![a-z])bitch(?:es)?(?![a-z]))", "(?i:(?<![a-z])asshole(?![a-z]))", "(?i:(?<![a-z])sex(?![a-z]))"));

	private ProfanityFilter() {
	}

	/** 바뀐 글의 길이는 원래의 두 배를 넘지 않는다 (하트는 두 글자로 저장된다. 이름 10자 → varchar(20), 메시지 50자 → varchar(100)) */
	static String mask(String text) {
		// 맥·아이폰 일부 앱은 한글을 자모로 풀어 보낸다(ㅆ+ㅣ). 합친 모양으로 바꿔서 찾는다
		String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
		return PROFANITY.matcher(composed).replaceAll(found -> hearts(found.group()));
	}

	private static String hearts(String word) {
		StringBuilder out = new StringBuilder();
		int letters = 0;
		for (char c : word.toCharArray()) {
			if (c == ' ') {
				out.append(c);
			}
			else if (c >= 'ㄱ' && c <= '힣') {
				out.append(HEART);
			}
			else if (Character.isLetter(c) && letters++ % 2 == 0) {
				out.append(HEART);
			}
		}
		return out.toString();
	}
}
