package org.forpdi.planning.structure.xml;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import java.io.InputStream;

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
}
