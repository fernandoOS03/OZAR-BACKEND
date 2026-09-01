package com.goodNews.genesis.modulos.participantes.entities;

import com.goodNews.genesis.modulos.viajes.entities.TravelInformationEntity;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoGrupoEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;

import com.goodNews.genesis.modulos.grupos.entities.GrupoEntity;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;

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
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "participantes")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ParticipantsEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
	@Column(name = "respuestas_dinamicas", columnDefinition = "jsonb")
	private java.util.Map<String, Object> respuestasDinamicas = new java.util.HashMap<>();

	// Helper methods
	/**
	 * Resuelve un valor de respuestasDinamicas por su llave canónica.
	 * Si no existe la llave exacta, busca una llave prefijada generada por el
	 * FormBuilder de la administración (ej: "key_1786033324323_0_nombres")
	 * que termine en "_&lt;llaveCanonica&gt;".
	 */
	private Object buscarValor(String... llaves) {
		if (respuestasDinamicas == null || respuestasDinamicas.isEmpty()) return null;
		for (String k : llaves) {
			if (respuestasDinamicas.containsKey(k)) return respuestasDinamicas.get(k);
		}
		for (String llave : llaves) {
			String sufijo = "_" + llave;
			for (java.util.Map.Entry<String, Object> e : respuestasDinamicas.entrySet()) {
				if (e.getKey().endsWith(sufijo)) return e.getValue();
			}
		}
		return null;
	}

	public String getIdentificador() {
		Object val = buscarValor("nroDocumento", "numeroDocumento", "documentoIdentidad", "documento", "identificador");
		return val != null ? String.valueOf(val) : null;
	}

	public String getTipoDocumento() {
		Object val = buscarValor("tipoDocumento", "tipoDoc", "tipo_documento");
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

	public String getPais() {
		Object val = buscarValor("pais");
		return val != null ? String.valueOf(val) : null;
	}

	public String getGenero() {
		Object val = buscarValor("genero");
		return val != null ? String.valueOf(val) : null;
	}

	public String getTelefono() {
		Object val = buscarValor("telefono", "celular");
		return val != null ? String.valueOf(val) : null;
	}

	public java.time.LocalDate getFechaNacimiento() {
		Object fechaRaw = buscarValor("fechaNacimiento", "fecha_nacimiento", "birthdate");
		if (fechaRaw != null) {
			try {
				String raw = String.valueOf(fechaRaw).trim();
				if (raw.contains("T")) {
					raw = raw.split("T")[0];
				}
				return java.time.LocalDate.parse(raw);
			} catch (Exception e) {
				return null;
			}
		}
		return null;
	}



	@Enumerated(EnumType.STRING)
	@Column(name = "estado_pago", length = 30)
	private EstadoPagoEnum estadoPago;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_transporte", length = 30)
	private EstadoTransporteEnum estadoTransporte;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_grupo", length = 30)
	private EstadoGrupoEnum estadoGrupo;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_hospedaje", length = 30)
	private EstadoHospedajeEnum estadoHospedaje;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_general", length = 30)
	private EstadoGeneralEnum estadoGeneral;

	@Column(name = "fecha_registro")
	private LocalDateTime fechaRegistro;

	@Column(name = "codigo_viaje", length = 5)
	private String codigoViaje;

	// Relacion con informacion de viaje
	@OneToOne(mappedBy = "participante", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private TravelInformationEntity travelInformation;

	@OneToOne(mappedBy = "participante", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private AccountPayEntity accountPay;

	// Relacion con el grupo asignado (nullable: null = sin grupo aún)
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "grupo_id")
	private GrupoEntity grupo;

	// Relacion con la habitacion asignada (nullable: null = sin habitacion aún)
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "habitacion_id")
	private HabitacionEntity habitacion;

	// Esto asigna la fecha actual al registrar el participante
	// Ademas se le asigna un estado por defecto en caso no se asigne uno
	@PrePersist
	public void onCreate() {
		this.fechaRegistro = LocalDateTime.now();
		if (this.codigoViaje == null) {
			this.codigoViaje = generarCodigoViaje();
		}
		if (this.estadoGeneral == null) {
			this.estadoGeneral = EstadoGeneralEnum.INSCRITO;
		}
		if (this.estadoPago == null) {
			this.estadoPago = EstadoPagoEnum.PENDIENTE;
		}
		if (this.estadoTransporte == null) {
			this.estadoTransporte = EstadoTransporteEnum.PENDIENTE;
		}
		if (this.estadoGrupo == null) {
			this.estadoGrupo = EstadoGrupoEnum.PENDIENTE;
		}
		if (this.estadoHospedaje == null) {
			this.estadoHospedaje = EstadoHospedajeEnum.PENDIENTE;
		}
	}

	private String generarCodigoViaje() {
		String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
		SecureRandom random = new SecureRandom();
		StringBuilder sb = new StringBuilder(5);
		for (int i = 0; i < 5; i++) {
			sb.append(chars.charAt(random.nextInt(chars.length())));
		}
		return sb.toString();
	}

}



