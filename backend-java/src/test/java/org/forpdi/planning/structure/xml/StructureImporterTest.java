package org.forpdi.planning.structure.xml;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.dom4j.DocumentException;
import org.forpdi.planning.structure.StructureBS;
import org.junit.Test;

public class StructureImporterTest {

	@Test
	public void importaAEstruturaForplad() throws Exception {
		try (InputStream xml = this.getClass().getResourceAsStream("/structure_forplad_2.0.xml")) {
			assertNotNull("XML de exemplo no classpath", xml);
			StructureImporter importer = new StructureImporter(xml, StructureBS.SCHEMA, null);
			assertNotNull(importer.readedStructure);
			assertNotNull(importer.readedStructure.name);
			assertFalse(importer.readedStructure.levels.isEmpty());
			assertEquals("O primeiro nível tem atributos", false,
					importer.readedStructure.levels.get(0).attributes.isEmpty());
		}
	}

	@Test
	public void recusaXmlComEntidades() throws Exception {
		String xml = "<!DOCTYPE structure [<!ENTITY nome \"valor\">]><structure><name>&nome;</name></structure>";
		try {
			new StructureImporter(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), StructureBS.SCHEMA, null);
			fail("Aceitou um XML com DTD");
		} catch (DocumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("DOCTYPE"));
		}
	}

	@Test
	public void leOArquivoNaCodificacaoQueEleDeclara() throws Exception {
		for (Charset codificacao : new Charset[] { StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1 }) {
			String xml = "<?xml version=\"1.0\" encoding=\"" + codificacao + "\"?><structure><structureName>Gestão</structureName>"
					+ "<structureLevels></structureLevels></structure>";
			assertEquals("Gestão", new StructureImporter(new ByteArrayInputStream(xml.getBytes(codificacao)), StructureBS.SCHEMA, null)
					.readedStructure.name);
		}
		String semDeclarar = "<structure><structureName>Gestão</structureName></structure>";
		try {
			new StructureImporter(new ByteArrayInputStream(semDeclarar.getBytes(StandardCharsets.ISO_8859_1)), StructureBS.SCHEMA, null);
			fail("Trocou os acentos sem avisar");
		} catch (DocumentException ex) {
			assertNotNull(ex.getMessage());
		}
	}
}
