package top.inept.videomcp

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import org.springframework.web.service.registry.ImportHttpServices

@SpringBootApplication
@ConfigurationPropertiesScan
@ImportHttpServices(
	group = "bilibili",
	basePackages = ["top.inept.videomcp.clients.bilibili"]
)
class VideoMcpApplication

fun main(args: Array<String>) {
	runApplication<VideoMcpApplication>(*args)
}
