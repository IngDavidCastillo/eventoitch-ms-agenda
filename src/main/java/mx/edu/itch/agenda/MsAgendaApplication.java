package mx.edu.itch.agenda;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MsAgendaApplication {

	public static void main(String[] args) {
		// Todas las fechas y horas en hora local de Mexico (contrato, seccion 2)
		TimeZone.setDefault(TimeZone.getTimeZone("America/Mexico_City"));
		SpringApplication.run(MsAgendaApplication.class, args);
	}

}
