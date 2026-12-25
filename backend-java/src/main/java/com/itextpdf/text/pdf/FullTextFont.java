package com.itextpdf.text.pdf;

import java.io.IOException;

import com.itextpdf.text.DocumentException;

/**
 * Mostra um quadrado no lugar de cada símbolo que a fonte não tem. O iText os apaga sem aviso, o que pode mudar o sentido
 * do texto. Está neste pacote porque a classe estendida só é visível nele.
 */
public class FullTextFont extends TrueTypeFontUnicode {

	private static final int SQUARE = 0x25A1;

	public FullTextFont(String name, byte[] content) throws DocumentException, IOException {
		super(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, content, false);
	}

	@Override
	public int[] getMetricsTT(int character) {
		int[] metrics = super.getMetricsTT(character);
		return metrics != null || isInvisible(character) ? metrics : super.getMetricsTT(SQUARE);
	}

	/** Sem isto, o texto copiado do PDF traria, em todos os quadrados, o primeiro símbolo que faltou. */
	@Override
	public PdfStream getToUnicode(Object[] metrics) {
		int[] square = super.getMetricsTT(SQUARE);
		for (Object metric : metrics) {
			if (square != null && ((int[]) metric)[0] == square[0]) {
				((int[]) metric)[2] = SQUARE;
			}
		}
		return super.getToUnicode(metrics);
	}

	/** Junções, variações de emojis e caracteres de controle nunca aparecem. */
	private static boolean isInvisible(int character) {
		int type = Character.getType(character);
		return type == Character.CONTROL || type == Character.FORMAT || type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
				|| type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR;
	}
}
