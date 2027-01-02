package com.example.shopping.global.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.example.shopping.global.mail.EmailSender.EmailSendException;

/**
 * 메일이 가지 않은 것이 확실한지를 메일 서버의 답으로 가린다(#314). 갔을 수도 있는데 거절로 보면 발주가 두 번 나간다.
 */
class SmtpEmailSenderTest {

	@Test
	void 메일_서버가_받으면_예외가_없다() throws IOException {
		try (FakeSmtpServer server = new FakeSmtpServer("250 ok", "250 queued", false)) {
			assertThatCode(() -> send(server.port())).doesNotThrowAnyException();
		}
	}

	@Test
	void 받는_주소나_본문을_거절하면_가지_않은_것이_확실하다() throws IOException {
		try (FakeSmtpServer server = new FakeSmtpServer("550 no such user", "250 queued", false)) {
			assertThat(failure(server.port()).isRejected()).isTrue();
		}
		try (FakeSmtpServer server = new FakeSmtpServer("250 ok", "554 rejected", false)) {
			assertThat(failure(server.port()).isRejected()).isTrue();
		}
	}

	@Test
	void 접속하지_못하면_가지_않은_것이_확실하다() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		assertThat(failure(closedPort).isRejected()).isTrue();
	}

	@Test
	void 본문을_보낸_뒤_연결이_끊기거나_응답이_없으면_갔는지_알_수_없다() throws IOException {
		try (FakeSmtpServer server = new FakeSmtpServer("250 ok", null, false)) {
			assertThat(failure(server.port()).isRejected()).isFalse();
		}
		try (FakeSmtpServer server = new FakeSmtpServer("250 ok", null, true)) {
			assertThat(failure(server.port()).isRejected()).isFalse();
		}
	}

	private static EmailSendException failure(int port) {
		EmailSendException failure = catchThrowableOfType(EmailSendException.class, () -> send(port));
		assertThat(failure).isNotNull();
		return failure;
	}

	private static void send(int port) {
		JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
		mailSender.setHost("127.0.0.1");
		mailSender.setPort(port);
		mailSender.getJavaMailProperties().put("mail.smtp.connectiontimeout", "1000");
		mailSender.getJavaMailProperties().put("mail.smtp.timeout", "1000");
		new SmtpEmailSender(mailSender, "shop@example.com").send("supplier@example.com", "발주서", "본문");
	}

	/** 메일 한 통만 받는 메일 서버 대역 */
	private static final class FakeSmtpServer implements AutoCloseable {

		private final ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));

		/**
		 * @param recipientReply 받는 주소(RCPT TO)에 대한 답
		 * @param bodyReply      본문을 다 받은 뒤의 답. null이면 답하지 않는다.
		 * @param silent         답하지 않을 때 연결을 열어 둘지(응답 시간 초과). false면 바로 끊는다.
		 */
		FakeSmtpServer(String recipientReply, String bodyReply, boolean silent) throws IOException {
			Thread.ofVirtual().start(() -> {
				try (Socket client = socket.accept()) {
					serve(client, recipientReply, bodyReply, silent);
				} catch (IOException | InterruptedException e) {
					// 테스트가 먼저 연결을 닫으면 끝난다.
				}
			});
		}

		private static void serve(Socket client, String recipientReply, String bodyReply, boolean silent)
				throws IOException, InterruptedException {
			BufferedReader in = new BufferedReader(
					new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
			OutputStream out = client.getOutputStream();
			reply(out, "220 test");
			for (String line = in.readLine(); line != null; line = in.readLine()) {
				if (line.startsWith("RCPT")) {
					reply(out, recipientReply);
				} else if (line.equals("DATA")) {
					reply(out, "354 go");
					while (!".".equals(in.readLine())) {
						// 본문은 버린다.
					}
					if (bodyReply == null) {
						if (silent) {
							Thread.sleep(3_000);
						}
						return;
					}
					reply(out, bodyReply);
				} else if (line.equals("QUIT")) {
					reply(out, "221 bye");
					return;
				} else {
					reply(out, "250 ok");
				}
			}
		}

		private static void reply(OutputStream out, String text) throws IOException {
			out.write((text + "\r\n").getBytes(StandardCharsets.UTF_8));
			out.flush();
		}

		int port() {
			return socket.getLocalPort();
		}

		@Override
		public void close() throws IOException {
			socket.close();
		}
	}
}
