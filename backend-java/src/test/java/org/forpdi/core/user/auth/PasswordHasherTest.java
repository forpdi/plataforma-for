package org.forpdi.core.user.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.user.User;
import org.forpdi.core.user.UserBS;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.testes.Cenario;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.util.CryptManager;

public class PasswordHasherTest {

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void usaSaltDiferenteACadaHash() {
		String primeiro = PasswordHasher.hash("senha$forte\\1");
		assertNotEquals(primeiro, PasswordHasher.hash("senha$forte\\1"));
		assertTrue(PasswordHasher.matches("senha$forte\\1", primeiro));
		assertFalse(PasswordHasher.matches("senha$forte\\2", primeiro));
		assertFalse(PasswordHasher.needsRehash(primeiro));
	}

	@Test
	public void recusaSenhaVaziaEUsuarioSemSenha() {
		assertFalse(PasswordHasher.matches("", PasswordHasher.hash("x")));
		assertFalse(PasswordHasher.matches(null, PasswordHasher.hash("x")));
		assertFalse(PasswordHasher.matches("x", null));
	}

	@Test
	public void refazOHashAntigoNoLogin() {
		User user = cenario.usuario("ana@a.edu.br", AccessLevels.NONE);
		user.setPassword(CryptManager.passwordHash("senha-antiga"));
		cenario.dao().persist(user);
		cenario.novaRequisicao();

		UserBS bs = cenario.executarBS(UserBS.class);
		assertNull(bs.authenticate("ana@a.edu.br", "errada"));
		assertNotNull(bs.authenticate("ana@a.edu.br", "senha-antiga"));

		cenario.novaRequisicao();
		assertFalse(PasswordHasher.needsRehash(cenario.dao().exists(user.getId(), User.class).getPassword()));
		assertNotNull(cenario.executarBS(UserBS.class).authenticate("ana@a.edu.br", "senha-antiga"));
	}

	@Test
	public void naoAutenticaUsuarioExcluido() {
		User user = cenario.usuario("ana@a.edu.br", AccessLevels.NONE);
		user.setPassword(PasswordHasher.hash("senha-forte"));
		user.setDeleted(true);
		cenario.dao().persist(user);
		assertNull(cenario.executarBS(UserBS.class).authenticate("ana@a.edu.br", "senha-forte"));
	}

	@Test
	public void politicaExigeTamanhoMinimo() {
		assertNotNull(PasswordPolicy.validate(null));
		assertNotNull(PasswordPolicy.validate("12345"));
		assertNotNull(PasswordPolicy.validate(new String(new char[129]).replace((char) 0, 'a')));
		assertEquals(null, PasswordPolicy.validate("12345678"));
	}
}
