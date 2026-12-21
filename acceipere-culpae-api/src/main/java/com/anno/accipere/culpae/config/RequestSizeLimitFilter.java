package com.anno.accipere.culpae.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses request bodies over a size cap (413), so one request cannot make the
 * server read and parse an unbounded amount of JSON. Checks the declared
 * Content-Length up front and also counts bytes as they are read, for chunked
 * uploads that don't declare a length.
 */
public class RequestSizeLimitFilter extends OncePerRequestFilter {

	private static final String BODY = "{\"error\":\"Request body is too large\",\"details\":[]}";

	private final long maxBytes;

	public RequestSizeLimitFilter(long maxBytes) {
		this.maxBytes = maxBytes;
	}

	/** Thrown when a chunked body passes the cap while being read. */
	public static class TooLargeException extends IOException {
		private static final long serialVersionUID = 1L;

		TooLargeException() {
			super("Request body is too large");
		}
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (request.getContentLengthLong() > maxBytes) {
			reject(response);
			return;
		}
		chain.doFilter(new Capped(request, maxBytes), response);
	}

	static void reject(HttpServletResponse response) throws IOException {
		response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getOutputStream().write(BODY.getBytes(StandardCharsets.UTF_8));
	}

	private static final class Capped extends HttpServletRequestWrapper {
		private final long max;
		private ServletInputStream stream;

		Capped(HttpServletRequest request, long max) {
			super(request);
			this.max = max;
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			if (stream == null) {
				ServletInputStream in = super.getInputStream();
				stream = new ServletInputStream() {
					private long count;

					private void add(long n) throws IOException {
						if (n > 0 && (count += n) > max) {
							throw new TooLargeException();
						}
					}

					@Override
					public int read() throws IOException {
						int b = in.read();
						if (b >= 0) {
							add(1);
						}
						return b;
					}

					@Override
					public int read(byte[] buf, int off, int len) throws IOException {
						int n = in.read(buf, off, len);
						add(n);
						return n;
					}

					@Override
					public boolean isFinished() {
						return in.isFinished();
					}

					@Override
					public boolean isReady() {
						return in.isReady();
					}

					@Override
					public void setReadListener(ReadListener listener) {
						in.setReadListener(listener);
					}
				};
			}
			return stream;
		}

		@Override
		public java.io.BufferedReader getReader() throws IOException {
			return new java.io.BufferedReader(new java.io.InputStreamReader(getInputStream(),
					getCharacterEncoding() == null ? StandardCharsets.UTF_8.name() : getCharacterEncoding()));
		}
	}
}
