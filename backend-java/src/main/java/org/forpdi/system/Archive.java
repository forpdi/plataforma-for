package org.forpdi.system;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.forpdi.core.company.Company;

import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.serialization.SkipSerialization;

/**
 * Arquivo anexado por um usuário.
 *
 * @author Matheus Nascimento
 */
@Entity(name = Archive.TABLE)
@Table(name = Archive.TABLE)
public class Archive extends SimpleLogicalDeletableEntity {
	public static final String TABLE = "fpdi_archive";
	private static final long serialVersionUID = 1L;

	/** Nome original, usado só para exibição. */
	@Column(nullable = false, length = 255)
	private String name;

	/** Nome gerado pelo servidor. Nulo nos arquivos gravados pelas versões anteriores. */
	@SkipSerialization
	@Column(nullable = true, length = 64)
	private String storedName;

	/**
	 * Arquivo das versões anteriores, já copiado, que ainda falta apagar da pasta pública. É o nome no
	 * disco, em que cada caractere é um byte.
	 */
	@SkipSerialization
	@Column(nullable = true, length = 255)
	private String publishedName;

	/** Instituição dona do arquivo. Nula nos arquivos gravados pelas versões anteriores. */
	@SkipSerialization
	@ManyToOne(targetEntity = Company.class, optional = true, fetch = FetchType.EAGER)
	private Company company;

	/** Indica que a busca pela instituição de um arquivo antigo já foi feita, com ou sem sucesso. */
	@SkipSerialization
	@Column(nullable = true)
	private Boolean ownerSearched;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getStoredName() {
		return storedName;
	}

	public void setStoredName(String storedName) {
		this.storedName = storedName;
	}

	public String getPublishedName() {
		return publishedName;
	}

	public void setPublishedName(String publishedName) {
		this.publishedName = publishedName;
	}

	public Company getCompany() {
		return company;
	}

	public void setCompany(Company company) {
		this.company = company;
	}

	public Boolean getOwnerSearched() {
		return ownerSearched;
	}

	public void setOwnerSearched(Boolean ownerSearched) {
		this.ownerSearched = ownerSearched;
	}
}
