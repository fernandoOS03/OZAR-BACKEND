package com.goodNews.genesis.modulos.participantes.entities;

import com.goodNews.genesis.modulos.grupos.entities.GrupoEntity;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;
import com.goodNews.genesis.modulos.participantes.utils.CodigoViajeGenerator;
import com.goodNews.genesis.modulos.viajes.entities.TravelInformationEntity;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoGrupoEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;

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
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "participantes")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParticipantsEntity {

	// ==========================================
	// 1. IDENTIFICADOR Y CAMPOS DE BASE DE DATOS
	// ==========================================

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "respuestas_dinamicas", columnDefinition = "jsonb")
	@Builder.Default
	private Map<String, Object> respuestasDinamicas = new HashMap<>();

	@Column(name = "codigo_viaje", length = 5)
	private String codigoViaje;

	/**
	 * Categoría de tarifa asignada al inscribirse.
	 * Debe corresponder a un valor en configuracion_tarifa.categoria.
	 * Ejemplos: GENERAL, ADULTO, NIÑO, VIP.
	 */
	@Column(name = "categoria_tarifa", length = 30, nullable = false)
	@Builder.Default
	private String categoriaTarifa = "GENERAL";

	// ESTADOS (Valores inicializados por defecto)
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

	// AUDITORÍA Y FECHAS
	@Column(name = "fecha_registro")
	private LocalDateTime fechaRegistro;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	// ==========================================
	// 2. RELACIONES JPA
	// ==========================================

	@OneToOne(mappedBy = "participante", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private TravelInformationEntity travelInformation;

	@OneToOne(mappedBy = "participante", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private AccountPayEntity accountPay;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "grupo_id")
	private GrupoEntity grupo;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "habitacion_id")
	private HabitacionEntity habitacion;

	// ==========================================
	// 3. CICLO DE VIDA JPA (Lifecycle Callbacks)
	// ==========================================

	@PrePersist
	public void onCreate() {
		LocalDateTime now = LocalDateTime.now();
		if (this.fechaRegistro == null) {
			this.fechaRegistro = now;
		}
		this.createdAt = now;
		this.updatedAt = now;

		if (this.codigoViaje == null) {
			this.codigoViaje = CodigoViajeGenerator.generar();
		}
	}

	@PreUpdate
	public void onUpdate() {
		this.updatedAt = LocalDateTime.now();
	}

	// ==========================================
	// 4. GETTERS DE CONVENIENCIA (JSON Dinámico)
	// ==========================================

	public String getIdentificador() {
		Object val = buscarValor("nroDocumento");
		return val != null ? String.valueOf(val) : null;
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
			try {
				String raw = String.valueOf(fechaRaw).trim();
				if (raw.contains("T")) {
					raw = raw.split("T")[0];
				}
				return LocalDate.parse(raw);
			} catch (Exception e) {
				return null;
			}
		}
		return null;
	}

	// ==========================================
	// 5. MÉTODOS AUXILIARES PRIVADOS
	// ==========================================

	private Object buscarValor(String llave) {
		if (respuestasDinamicas == null || respuestasDinamicas.isEmpty())
			return null;
		return respuestasDinamicas.get(llave);
	}

}
