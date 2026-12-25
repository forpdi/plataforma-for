package org.forpdi.system;

import java.io.IOException;
import java.io.InputStream;

import com.itextpdf.text.BaseColor;
import com.itextpdf.text.DocumentException;
import com.itextpdf.text.Font;
import com.itextpdf.text.FontProvider;
import com.itextpdf.text.pdf.BaseFont;

/**
 * As fontes dos PDFs. A Liberation Serif tem as mesmas medidas da Times, que não tem símbolos como ≥ e →: o iText os
 * apagava sem aviso, e "≥ 10" virava "10".
 */
final class PdfFonts {

	private static final BaseFont REGULAR = load("Regular");
	private static final BaseFont BOLD = load("Bold");
	private static final BaseFont ITALIC = load("Italic");
	private static final BaseFont BOLD_ITALIC = load("BoldItalic");

	/** As fontes dos textos com formatação. */
	static final FontProvider PROVIDER = new FontProvider() {
		@Override
		public boolean isRegistered(String name) {
			return true;
		}

		@Override
		public Font getFont(String name, String encoding, boolean embedded, float size, int style, BaseColor color) {
			boolean bold = style != Font.UNDEFINED && (style & Font.BOLD) != 0;
			boolean italic = style != Font.UNDEFINED && (style & Font.ITALIC) != 0;
			BaseFont base = bold ? italic ? BOLD_ITALIC : BOLD : italic ? ITALIC : REGULAR;
			return new Font(base, size, style == Font.UNDEFINED ? style : style & ~Font.BOLDITALIC, color);
		}
	};

	private PdfFonts() {
	}

	static Font regular(float size) {
		return new Font(REGULAR, size);
	}

	static Font regular(float size, BaseColor color) {
		return new Font(REGULAR, size, Font.NORMAL, color);
	}

	static Font bold(float size) {
		return new Font(BOLD, size);
	}

	static Font italic(float size) {
		return new Font(ITALIC, size);
	}

	private static BaseFont load(String style) {
		String name = "LiberationSerif-" + style + ".ttf";
		try (InputStream input = PdfFonts.class.getResourceAsStream("/fonts/" + name)) {
			return BaseFont.createFont(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, input.readAllBytes(), null);
		} catch (IOException | DocumentException ex) {
			throw new IllegalStateException("A fonte " + name + " não pôde ser lida.", ex);
		}
	}
}
