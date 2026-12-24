package org.forpdi.core.user.auth;

import java.io.Serializable;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import org.forpdi.core.user.User;

import br.com.caelum.vraptor.serialization.SkipSerialization;

/**
 * 
 * @author Renato R. R. de Oliveira
 *
 */
@Entity(name = UserAccessToken.TABLE)
@Table(name = UserAccessToken.TABLE)
public class UserAccessToken implements Serializable {
	public static final String TABLE = "fpdi_user_access_token";
	private static final long serialVersionUID = 1L;
	
	@Id
	@Column(nullable=false, length=128)
	private String token;
	
	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable=false)
	private Date creation;
	
	@Column(nullable=false, length=64)
	private String creationIp;

	@Temporal(TemporalType.TIMESTAMP)
	@Column(nullable=false)
	private Date expiration;
	
	@Column(nullable=false)
	private Long ttl = 86400000L * 7L;

	@ManyToOne(targetEntity=User.class, fetch=FetchType.EAGER, optional=false)
	private User user;
	
	/** Valor entregue ao cliente. Só existe na requisição que criou o token. */
	@Transient
	@SkipSerialization
	private String rawToken;

	/** Resumo do token, usado como identificador no banco. */
	public String getToken() {
		return token;
	}

	public String getRawToken() {
		return rawToken;
	}

	public void setRawToken(String rawToken) {
		this.rawToken = rawToken;
		this.token = SecureTokens.digest(rawToken);
	}

	public void setToken(String token) {
		this.token = token;
	}

	public Date getCreation() {
		return creation;
	}

	public void setCreation(Date creation) {
		this.creation = creation;
	}

	public String getCreationIp() {
		return creationIp;
	}

	public void setCreationIp(String creationIp) {
		this.creationIp = creationIp;
	}

	public Long getTtl() {
		return ttl;
	}

	public void setTtl(Long ttl) {
		this.ttl = ttl;
	}

	public User getUser() {
		return user;
	}

	public void setUser(User user) {
		this.user = user;
	}

	public Date getExpiration() {
		return expiration;
	}

	public void setExpiration(Date expiration) {
		this.expiration = expiration;
	}
	
}
