package org.forpdi.core.utils;

/** Tratamento de textos que serão inseridos em HTML. */
public final class Html {

	private Html() {
	}

	/** Converte o texto para que seja exibido como foi escrito, sem ser interpretado como HTML. */
	public static String escape(String text) {
		if (text == null) {
			return null;
		}
		StringBuilder escaped = new StringBuilder(text.length() + 16);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			switch (c) {
			case '&':
				escaped.append("&amp;");
				break;
			case '<':
				escaped.append("&lt;");
				break;
			case '>':
				escaped.append("&gt;");
				break;
			case '"':
				escaped.append("&quot;");
				break;
			case '\'':
				escaped.append("&#39;");
				break;
			default:
				escaped.append(c);
			}
		}
		return escaped.toString();
	}
}
