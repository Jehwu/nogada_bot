package dev.nogadabot;

/**
 * 바닐라는 마우스 버튼을 떼고 있으면 매 틱 채굴과 아이템 사용을 취소함.
 * 봇이 하는 중일 때만 그 취소를 막기 위한 값.
 */
public final class Hooks {
	public static boolean keepMining;
	public static boolean keepUsing;

	private Hooks() {}
}
