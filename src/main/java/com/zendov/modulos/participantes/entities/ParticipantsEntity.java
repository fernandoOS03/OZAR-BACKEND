package com.zendov.modulos.participantes.entities;

import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.zendov.core.exceptions.BadRequestException;

@Entity
@Table(name = "participantes")
@SQLRestriction("deleted_at IS NULL")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParticipantsEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "respuestas_dinamicas", columnDefinition = "jsonb")
	@Builder.Default
	private Map<String, Object> respuestasDinamicas = new HashMap<>();

	@Column(name = "codigo_viaje", length = 5)
	private String codigoViaje;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_general", length = 30)
	@Builder.Default
	private EstadoGeneralEnum estadoGeneral = EstadoGeneralEnum.INSCRITO;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_pago", length = 30)
	@Builder.Default
	private EstadoPagoEnum estadoPago = EstadoPagoEnum.PENDIENTE;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_transporte", length = 30)
	@Builder.Default
	private EstadoTransporteEnum estadoTransporte = EstadoTransporteEnum.PENDIENTE;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_grupo", length = 30)
	@Builder.Default
	private EstadoGrupoEnum estadoGrupo = EstadoGrupoEnum.PENDIENTE;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_hospedaje", length = 30)
	@Builder.Default
	private EstadoHospedajeEnum estadoHospedaje = EstadoHospedajeEnum.PENDIENTE;

	@Column(name = "categoria_tarifa", length = 30, nullable = false)
	@Builder.Default
	private String categoriaTarifa = "GENERAL";

	@Column(name = "fecha_registro")
	private LocalDateTime fechaRegistro;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@Column(name = "deleted_at")
	private LocalDateTime deletedAt;

	@OneToOne(mappedBy = "participante", cascade = { CascadeType.PERSIST, CascadeType.MERGE }, fetch = FetchType.LAZY)
	private TravelInformationEntity travelInformation;

	@OneToOne(mappedBy = "participante", cascade = { CascadeType.PERSIST, CascadeType.MERGE }, fetch = FetchType.LAZY)
	private AccountPayEntity accountPay;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "grupo_id")
	private GrupoEntity grupo;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "habitacion_id")
	private HabitacionEntity habitacion;

	@PrePersist
	public void onCreate() {
		LocalDateTime now = LocalDateTime.now();
		if (this.fechaRegistro == null) {
			this.fechaRegistro = now;
		}
		this.createdAt = now;
		this.updatedAt = now;
	}

	@PreUpdate
	public void onUpdate() {
		this.updatedAt = LocalDateTime.now();
	}

	public String getIdentificador() {
		Object val = buscarValor("nroDocumento");
		return val != null ? String.valueOf(val) : null;
	}

	public String getNroDocumento() {
		return getIdentificador();
	}

	public String getTipoDocumento() {
		Object val = buscarValor("tipoDocumento");
		return val != null ? String.valueOf(val) : null;
	}

	public String getEmail() {
		Object val = buscarValor("email");
		return val != null ? String.valueOf(val) : null;
	}

	public String getNombres() {
		Object val = buscarValor("nombres");
		return val != null ? String.valueOf(val) : null;
	}

	public String getApellidos() {
		Object val = buscarValor("apellidos");
		return val != null ? String.valueOf(val) : null;
	}

	public String getNombreCompleto() {
		String nom = getNombres();
		String ape = getApellidos();
		if (nom != null && !nom.isBlank() && ape != null && !ape.isBlank())
			return (nom.trim() + " " + ape.trim()).trim();
		if (nom != null && !nom.isBlank())
			return nom.trim();
		if (ape != null && !ape.isBlank())
			return ape.trim();
		return null;
	}

	public String getPais() {
		Object val = buscarValor("pais");
		return val != null ? String.valueOf(val) : null;
	}

	public String getGenero() {
		Object val = buscarValor("genero");
		return val != null ? String.valueOf(val) : null;
	}

	public String getTelefono() {
		Object val = buscarValor("telefono");
		return val != null ? String.valueOf(val) : null;
	}

	public LocalDate getFechaNacimiento() {
		Object fechaRaw = buscarValor("fechaNacimiento");
		if (fechaRaw != null) {
			String raw = String.valueOf(fechaRaw).trim();
			if (raw.isEmpty()) {
				return null;
			}
			if (raw.contains("T")) {
				raw = raw.split("T")[0];
			}
			try {
				return LocalDate.parse(raw);
			} catch (DateTimeParseException e) {
				throw new BadRequestException("Formato inválido para la fecha de nacimiento: " + raw);
			}
		}
		return null;
	}

	private Object buscarValor(String llave) {
		if (respuestasDinamicas == null || respuestasDinamicas.isEmpty())
			return null;
		if (respuestasDinamicas.containsKey(llave)) {
			return respuestasDinamicas.get(llave);
		}
		if ("pais".equalsIgnoreCase(llave)) {
			for (String k : java.util.List.of("pais_de_residencia", "paisResidencia", "país", "country")) {
				if (respuestasDinamicas.containsKey(k))
					return respuestasDinamicas.get(k);
			}
		}
		if ("nombres".equalsIgnoreCase(llave)) {
			for (String k : java.util.List.of("nombre_s", "nombre", "nombres")) {
				if (respuestasDinamicas.containsKey(k))
					return respuestasDinamicas.get(k);
			}
		}
		if ("email".equalsIgnoreCase(llave)) {
			for (String k : java.util.List.of("correo_electronico", "correo", "email")) {
				if (respuestasDinamicas.containsKey(k))
					return respuestasDinamicas.get(k);
			}
		}
		if ("telefono".equalsIgnoreCase(llave)) {
			for (String k : java.util.List.of("numero_de_telefono", "telefono", "celular")) {
				if (respuestasDinamicas.containsKey(k))
					return respuestasDinamicas.get(k);
			}
		}
		if ("fechaNacimiento".equalsIgnoreCase(llave)) {
			for (String k : java.util.List.of("fecha_de_nacimiento", "fechaNacimiento", "fecha_nacimiento")) {
				if (respuestasDinamicas.containsKey(k))
					return respuestasDinamicas.get(k);
			}
		}
		return null;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		ParticipantsEntity that = (ParticipantsEntity) o;
		return id != null && Objects.equals(id, that.id);
	}

	@Override
	public int hashCode() {
		return getClass().hashCode();
	}
}