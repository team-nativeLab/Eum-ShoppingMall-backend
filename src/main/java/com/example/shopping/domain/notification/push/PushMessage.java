package com.example.shopping.domain.notification.push;

/**
 * 앱 푸시 한 건의 내용.
 *
 * @param type     알림 종류(앱이 data.type으로 받는다)
 * @param title    제목
 * @param body     내용
 * @param linkPath 누르면 이동할 화면 경로(앱이 data.linkPath로 받는다). 없으면 null
 */
public record PushMessage(String type, String title, String body, String linkPath) {
}
