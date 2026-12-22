package config

var (
	defaultNameServers = []string{
		"223.5.5.5",
		"119.29.29.29",
		"8.8.4.4",
		"1.0.0.1",
	}
	defaultFakeIPFilter = []string{

		"+.stun.*.*",
		"+.stun.*.*.*",
		"+.stun.*.*.*.*",
		"+.stun.*.*.*.*.*",

		"lens.l.google.com",

		"*.n.n.srv.nintendo.net",

		"+.stun.playstation.net",

		"xbox.*.*.microsoft.com",
		"*.*.xboxlive.com",

		"*.msftncsi.com",
		"*.msftconnecttest.com",

		"*.mcdn.bilivideo.cn",

		"WORKGROUP",
	}
	defaultFakeIPRange = "28.0.0.0/8"
)
