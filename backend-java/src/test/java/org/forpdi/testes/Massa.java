package org.forpdi.testes;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Transient;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.types.TextField;

/**
 * Cria sob demanda um registro válido de qualquer entidade, com todas as
 * dependências, sempre dentro da mesma instituição.
 */
public class Massa {

	private final BancoDeTeste banco;
	private final Company company;
	private final User user;
	private final Map<Class<?>, Object> criados = new HashMap<>();
	private final Map<String, Object> valores = new HashMap<>();
	private String marca = "";

	public Massa(BancoDeTeste banco, Company company, User user) {
		this.banco = banco;
		this.company = company;
		this.user = user;
		this.com("Attribute.type", TextField.class.getCanonicalName());
		this.com("Policy.probability", "[1]Baixa[2]Alta");
		this.com("Policy.impact", "[1]Pequeno[2]Grande");
		this.com("Policy.nline", 2);
		this.com("Policy.ncolumn", 2);
		this.com("Policy.matrix", "[0,0]Baixa;[0,1]Leve;[0,2]Grave;[1,0]Alta;[1,1]Grave;[1,2]Grave;[2,1]Pequeno;[2,2]Grande");
		this.com("Risk.probability", "Baixa");
		this.com("Risk.impact", "Pequeno");
		this.com("RiskLevel.level", "Leve");
		this.com("Risk.type", "Ameaça");
		this.com("Risk.periodicity", "Mensal");
	}

	/** Acrescenta um texto aos campos gerados, para reconhecer os dados em uma resposta. */
	public Massa marcar(String marca) {
		this.marca = marca;
		return this;
	}

	/** Define o valor de um campo, no formato Entidade.campo. */
	public Massa com(String campo, Object valor) {
		this.valores.put(campo, valor);
		return this;
	}

	/** Retorna o registro da entidade nesta instituição, criando-o na primeira vez. */
	@SuppressWarnings("unchecked")
	public <T> T um(Class<T> tipo) {
		if (tipo == Company.class) {
			return (T) this.company;
		}
		if (tipo == User.class) {
			return (T) this.user;
		}
		if (!this.criados.containsKey(tipo)) {
			T entidade = this.novo(tipo);
			this.criados.put(tipo, entidade);
			this.banco.salvar((java.io.Serializable) entidade);
		}
		return (T) this.criados.get(tipo);
	}

	/** Monta uma entidade válida sem gravá-la. */
	public <T> T novo(Class<T> tipo) {
		try {
			T entidade = tipo.newInstance();
			for (Class<?> classe = tipo; classe != Object.class; classe = classe.getSuperclass()) {
				for (Field campo : classe.getDeclaredFields()) {
					if (!Modifier.isStatic(campo.getModifiers()) && !campo.isAnnotationPresent(Transient.class)) {
						this.preencher(entidade, campo);
					}
				}
			}
			return entidade;
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Não foi possível criar " + tipo, ex);
		}
	}

	private void preencher(Object entidade, Field campo) throws ReflectiveOperationException {
		campo.setAccessible(true);
		String nome = entidade.getClass().getSimpleName() + "." + campo.getName();
		if (this.valores.containsKey(nome)) {
			campo.set(entidade, this.valores.get(nome));
			return;
		}
		if (campo.isAnnotationPresent(ManyToOne.class) || campo.isAnnotationPresent(OneToOne.class)) {
			if (!"parent".equals(campo.getName()) || campo.getType() != entidade.getClass()) {
				campo.set(entidade, this.um(campo.getType()));
			}
			return;
		}
		Column coluna = campo.getAnnotation(Column.class);
		if (coluna == null || coluna.nullable() || campo.getType().isPrimitive() || campo.get(entidade) != null) {
			return;
		}
		if ("attributeId".equals(campo.getName())) {
			campo.set(entidade, this.um(Attribute.class).getId());
		} else if (campo.getType() == String.class) {
			campo.set(entidade, campo.getName() + this.marca);
		} else if (campo.getType() == Date.class) {
			campo.set(entidade, new Date());
		} else if (campo.getType() == Double.class) {
			campo.set(entidade, 1.0);
		} else if (campo.getType() == Long.class) {
			campo.set(entidade, 1L);
		}
	}
}
