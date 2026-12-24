package org.forpdi.planning.fields;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.util.Arrays;
import java.util.function.Function;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.types.TextField;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.document.DocumentController;
import org.forpdi.planning.document.DocumentSection;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Um campo de tipo desconhecido impede abrir a página em que ele está. */
public class TiposDeCampoTest {

	private static final String TEXTO = TextField.class.getCanonicalName();

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		cenario.como(gerente);
	}

	private int gravados(Class<? extends Serializable> tipo) {
		cenario.novaRequisicao();
		return cenario.dao().newCriteria(tipo).list().size();
	}

	private void assertSoAceitaTiposConhecidos(Class<? extends Serializable> gravado, Function<String, Integer> criar) {
		for (String tipo : new String[] { "org.forpdi.Inexistente", "", null }) {
			assertEquals(tipo, Integer.valueOf(400), criar.apply(tipo));
			assertEquals("Nada é gravado", 0, gravados(gravado));
		}
		assertEquals(Integer.valueOf(200), criar.apply(TEXTO));
		assertTrue(gravados(gravado) > 0);
	}

	@Test
	public void campoDoDocumento() {
		Long secao = massa.um(DocumentSection.class).getId();
		assertSoAceitaTiposConhecidos(DocumentAttribute.class, tipo -> cenario
				.executar(DocumentController.class, "createAttribute", secao, "Campo", tipo, false).status());
	}

	@Test
	public void colunasDeTabela() {
		TableFields tabela = massa.um(TableFields.class);
		assertSoAceitaTiposConhecidos(TableStructure.class, tipo -> {
			tabela.setTableStructures(Arrays.asList(coluna(TEXTO), coluna(tipo)));
			return cenario.executar(FieldsController.class, "saveTableColumns", tabela).status();
		});
	}

	private static TableStructure coluna(String tipo) {
		TableStructure coluna = new TableStructure();
		coluna.setLabel("Coluna");
		coluna.setType(tipo);
		return coluna;
	}

	@Test
	public void colunasDeCronograma() {
		Schedule cronograma = massa.um(Schedule.class);
		assertSoAceitaTiposConhecidos(ScheduleStructure.class, tipo -> {
			ScheduleStructure valida = new ScheduleStructure();
			valida.setLabel("Coluna");
			valida.setType(TEXTO);
			ScheduleStructure outra = new ScheduleStructure();
			outra.setLabel("Coluna");
			outra.setType(tipo);
			cronograma.setScheduleStructures(Arrays.asList(valida, outra));
			return cenario.executar(FieldsController.class, "saveScheduleStructures", cronograma).status();
		});
	}
}
