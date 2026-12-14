package io.github.bingkkni.noloadingscreen.core;

/** 单人进入与多人切换期间追踪的客户端加载阶段。 */
public enum JoinPhase {
	NONE("none"),
	// 集成服务端启动前加载单人世界数据包与资源
	PREPARING_RESOURCES("preparingResources"),
	// 等待集成服务端就绪
	SERVER_BOOT("serverBoot"),
	// 服务端配置期：同步注册表、标签与资源包
	CONFIGURING("configuring"),
	// 配置完成，等待登录世界载荷
	WAITING_WORLD("waitingWorld"),
	// 接收世界与初始区块数据
	RECEIVING_CHUNKS("receivingChunks");

	private final String name;

	JoinPhase(final String name) {
		this.name = name;
	}

	public String translationKey() {
		return "noloadingscreen.phase." + this.name;
	}
}
