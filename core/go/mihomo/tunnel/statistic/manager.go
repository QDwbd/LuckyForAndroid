package statistic

import (
	"net"
	"os"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/metacubex/mihomo/common/atomic"

	"github.com/puzpuzpuz/xsync/v3"
	"github.com/shirou/gopsutil/v4/process"
)

var DefaultManager *Manager

func init() {
	DefaultManager = &Manager{
		connections:   xsync.NewMapOf[string, Tracker](),
		uploadTemp:    atomic.NewInt64(0),
		downloadTemp:  atomic.NewInt64(0),
		uploadBlip:    atomic.NewInt64(0),
		downloadBlip:  atomic.NewInt64(0),
		uploadTotal:   atomic.NewInt64(0),
		downloadTotal: atomic.NewInt64(0),
		process:       &process.Process{Pid: int32(os.Getpid())},
		dashPolicies:  make(map[string]int64),
		dashRules:     make(map[dashRuleKey]int64),
		dashHosts:     make(map[string]int64),
	}

	go DefaultManager.handle()
}

type Manager struct {
	connections   *xsync.MapOf[string, Tracker]
	uploadTemp    atomic.Int64
	downloadTemp  atomic.Int64
	uploadBlip    atomic.Int64
	downloadBlip  atomic.Int64
	uploadTotal   atomic.Int64
	downloadTotal atomic.Int64
	process       *process.Process
	memory        uint64

	// 仪表盘累计（服务启动起，ResetStatistic 清零），dashMu 保护以下全部字段
	dashMu       sync.Mutex
	dashGen      int64
	dashTotal    int64
	dashPolicies map[string]int64
	dashRules    map[dashRuleKey]int64
	dashHosts    map[string]int64
	// 最近关闭连接历史（上限 500，超限丢最旧），ResetStatistic 清空
	dashHistory []Connection
}

func (m *Manager) Join(c Tracker) {
	if info := c.Info(); info != nil && info.dashboard {
		policy := dashboardPolicy(info)
		rule := dashboardRule(info)
		host := dashboardHost(info)

		m.dashMu.Lock()
		if m.dashPolicies == nil {
			m.dashPolicies = make(map[string]int64)
			m.dashRules = make(map[dashRuleKey]int64)
			m.dashHosts = make(map[string]int64)
		}
		// 先定代数/策略/主机名再入表，Leave 和查询看到的都是完整字段。
		// 入表也在锁内：QueryDashboard 持锁叠加活跃连接时，要么连接
		// 还没入表也没计数，要么两者都已完成，不会出现只算一边。
		// xsync 的 Store 只拿自己的桶锁、回调不在桶锁内执行，
		// 全程锁序都是 dashMu -> 桶锁，不会死锁。
		info.generation = m.dashGen
		info.policy = policy
		info.host = host
		m.dashTotal++
		m.dashRules[dashRuleKey{name: rule, policy: policy}]++
		m.connections.Store(c.ID(), c)
		m.dashMu.Unlock()

		return
	}

	m.connections.Store(c.ID(), c)
}

func (m *Manager) Leave(c Tracker) {
	info := c.Info()
	if info == nil || !info.dashboard {
		m.connections.Delete(c.ID())

		return
	}

	m.dashMu.Lock()
	// 删表与记账在同一临界区：QueryDashboard 持锁时要么看到连接还在
	// 表里（叠加它的流量、累计里还没有），要么已删表且已记账，
	// 不会两边都算或两边都漏。
	m.connections.Delete(c.ID())
	traffic := info.UploadTotal.Load() + info.DownloadTotal.Load()
	// left 防重复 Close 双记；代数不同是 reset 前的旧连接，不记入新一轮
	if !info.left {
		info.left = true
		if info.generation == m.dashGen {
			m.dashHistory = append(m.dashHistory, connectionInfo(info, false))
			if len(m.dashHistory) > 500 {
				excess := len(m.dashHistory) - 500
				copy(m.dashHistory, m.dashHistory[excess:])
				m.dashHistory = m.dashHistory[:500]
			}
		}
		if info.generation == m.dashGen && traffic > 0 {
			m.dashPolicies[info.policy] += traffic
			if info.host != "" {
				// 主机名无界增长会让长跑服务内存和每秒查询排序越来越重；
				// 达到上限后只更新已有主机，新主机不再记（只影响主机名列表尾部）
				if _, ok := m.dashHosts[info.host]; ok || len(m.dashHosts) < 10000 {
					m.dashHosts[info.host] += traffic
				}
			}
		}
	}
	m.dashMu.Unlock()
}

func (m *Manager) Get(id string) (c Tracker) {
	if value, ok := m.connections.Load(id); ok {
		c = value
	}
	return
}

func (m *Manager) Range(f func(c Tracker) bool) {
	m.connections.Range(func(key string, value Tracker) bool {
		return f(value)
	})
}

func (m *Manager) PushUploaded(size int64) {
	m.uploadTemp.Add(size)
	m.uploadTotal.Add(size)
}

func (m *Manager) PushDownloaded(size int64) {
	m.downloadTemp.Add(size)
	m.downloadTotal.Add(size)
}

func (m *Manager) Now() (up int64, down int64) {
	return m.uploadBlip.Load(), m.downloadBlip.Load()
}

func (m *Manager) Memory() uint64 {
	m.updateMemory()
	return m.memory
}

func (m *Manager) Snapshot() *Snapshot {
	var connections []*TrackerInfo
	m.Range(func(c Tracker) bool {
		connections = append(connections, c.Info())
		return true
	})
	return &Snapshot{
		UploadTotal:   m.uploadTotal.Load(),
		DownloadTotal: m.downloadTotal.Load(),
		Connections:   connections,
		Memory:        m.memory,
	}
}

func (m *Manager) updateMemory() {
	stat, err := m.process.MemoryInfo()
	if err != nil {
		return
	}
	m.memory = stat.RSS
}

// ResetStatistic 清零全部仪表盘口径。reset 前已建立的旧连接按旧代数
// 处理：不再计入策略/主机名/连接数/规则命中（它们随后会被
// CloseAllConnections 关掉）；总量只累计 reset 之后实际传输的字节，
// 含旧连接在被关掉前传的那一点。总量清零与代数切换在同一临界区，
// QueryDashboard 看到的快照要么全是 reset 前、要么全是 reset 后。
func (m *Manager) ResetStatistic() {
	m.dashMu.Lock()
	m.uploadTemp.Store(0)
	m.uploadBlip.Store(0)
	m.uploadTotal.Store(0)
	m.downloadTemp.Store(0)
	m.downloadBlip.Store(0)
	m.downloadTotal.Store(0)
	m.dashGen++
	m.dashTotal = 0
	m.dashPolicies = make(map[string]int64)
	m.dashRules = make(map[dashRuleKey]int64)
	m.dashHosts = make(map[string]int64)
	m.dashHistory = nil
	m.dashMu.Unlock()
}

func (m *Manager) handle() {
	ticker := time.NewTicker(time.Second)

	for range ticker.C {
		m.uploadBlip.Store(m.uploadTemp.Swap(0))
		m.downloadBlip.Store(m.downloadTemp.Swap(0))
	}
}

type Snapshot struct {
	DownloadTotal int64          `json:"downloadTotal"`
	UploadTotal   int64          `json:"uploadTotal"`
	Connections   []*TrackerInfo `json:"connections"`
	Memory        uint64         `json:"memory"`
}

type dashRuleKey struct {
	name   string
	policy string
}

// 策略名取 Chain 最后一个（最外层策略组）；tracker 创建时拨号已完成，Chain 已完整
func dashboardPolicy(info *TrackerInfo) string {
	if len(info.Chain) > 0 {
		if name := info.Chain[len(info.Chain)-1]; name != "" {
			return name
		}
	}
	return "其他"
}

func dashboardRule(info *TrackerInfo) string {
	if info.RulePayload != "" {
		return info.RulePayload
	}
	if info.Rule != "" {
		return info.Rule
	}
	return "MATCH"
}

func dashboardHost(info *TrackerInfo) string {
	if info.Metadata == nil {
		return ""
	}
	if info.Metadata.Host != "" {
		return info.Metadata.Host
	}
	if info.Metadata.DstIP.IsValid() {
		return info.Metadata.DstIP.String()
	}
	return ""
}

type DashboardPolicy struct {
	Name    string `json:"name"`
	Traffic int64  `json:"traffic"`
}

type DashboardRule struct {
	Name   string `json:"name"`
	Policy string `json:"policy"`
	Count  int64  `json:"count"`
}

type DashboardHost = DashboardPolicy

type Dashboard struct {
	TotalConnections  int64             `json:"totalConnections"`
	ActiveConnections int64             `json:"activeConnections"`
	UploadNow         int64             `json:"uploadNow"`
	DownloadNow       int64             `json:"downloadNow"`
	UploadTotal       int64             `json:"uploadTotal"`
	DownloadTotal     int64             `json:"downloadTotal"`
	Policies          []DashboardPolicy `json:"policies"`
	Rules             []DashboardRule   `json:"rules"`
	Hosts             []DashboardHost   `json:"hosts"`
}

// QueryDashboard 返回仪表盘统计：已关闭连接的累计 + 活跃连接当前流量叠加。
// 全部连接数和规则命中在 Join 时已计（含活跃），这里只叠加策略/主机名流量。
func (m *Manager) QueryDashboard() *Dashboard {
	// 拷贝累计、叠加活跃连接、读总量全在锁内，快照与 Join/Leave/Reset
	// 原子一致。Range 的回调只读连接的原子计数和 Join 时定下的字段，
	// 不回调 Manager；xsync 先在桶锁内拷贝条目、释放桶锁后才调回调，
	// 锁序始终 dashMu -> 桶锁，不会死锁。代价是查询期间 Join/Leave
	// 短暂等待，连接数再多也只是遍历一遍的量级。
	// 注意总量由 PushUploaded/PushDownloaded 无锁累加，与每连接计数
	// 之间仍可能差在途的几个字节，这是热路径不加锁的取舍。
	m.dashMu.Lock()
	gen := m.dashGen
	total := m.dashTotal
	policies := make(map[string]int64, len(m.dashPolicies))
	for name, traffic := range m.dashPolicies {
		policies[name] = traffic
	}
	rules := make([]DashboardRule, 0, len(m.dashRules))
	for key, count := range m.dashRules {
		rules = append(rules, DashboardRule{Name: key.name, Policy: key.policy, Count: count})
	}
	hosts := make(map[string]int64, len(m.dashHosts))
	for name, traffic := range m.dashHosts {
		hosts[name] = traffic
	}

	var active int64
	m.Range(func(c Tracker) bool {
		info := c.Info()
		if info == nil || !info.dashboard || info.generation != gen {
			return true
		}
		active++
		if traffic := info.UploadTotal.Load() + info.DownloadTotal.Load(); traffic > 0 {
			policies[info.policy] += traffic
			if info.host != "" {
				hosts[info.host] += traffic
			}
		}
		return true
	})

	dashboard := &Dashboard{
		TotalConnections:  total,
		ActiveConnections: active,
		Policies:          make([]DashboardPolicy, 0, len(policies)),
		Rules:             rules,
		Hosts:             make([]DashboardHost, 0, len(hosts)),
	}
	dashboard.UploadNow, dashboard.DownloadNow = m.Now()
	dashboard.UploadTotal = m.uploadTotal.Load()
	dashboard.DownloadTotal = m.downloadTotal.Load()
	m.dashMu.Unlock()

	for name, traffic := range policies {
		dashboard.Policies = append(dashboard.Policies, DashboardPolicy{Name: name, Traffic: traffic})
	}
	sort.Slice(dashboard.Policies, func(i, j int) bool {
		if dashboard.Policies[i].Traffic != dashboard.Policies[j].Traffic {
			return dashboard.Policies[i].Traffic > dashboard.Policies[j].Traffic
		}
		return dashboard.Policies[i].Name < dashboard.Policies[j].Name
	})

	sort.Slice(dashboard.Rules, func(i, j int) bool {
		if dashboard.Rules[i].Count != dashboard.Rules[j].Count {
			return dashboard.Rules[i].Count > dashboard.Rules[j].Count
		}
		if dashboard.Rules[i].Name != dashboard.Rules[j].Name {
			return dashboard.Rules[i].Name < dashboard.Rules[j].Name
		}
		return dashboard.Rules[i].Policy < dashboard.Rules[j].Policy
	})
	if len(dashboard.Rules) > 20 {
		dashboard.Rules = dashboard.Rules[:20]
	}

	for name, traffic := range hosts {
		dashboard.Hosts = append(dashboard.Hosts, DashboardHost{Name: name, Traffic: traffic})
	}
	sort.Slice(dashboard.Hosts, func(i, j int) bool {
		if dashboard.Hosts[i].Traffic != dashboard.Hosts[j].Traffic {
			return dashboard.Hosts[i].Traffic > dashboard.Hosts[j].Traffic
		}
		return dashboard.Hosts[i].Name < dashboard.Hosts[j].Name
	})
	if len(dashboard.Hosts) > 50 {
		dashboard.Hosts = dashboard.Hosts[:50]
	}

	return dashboard
}

type Connection struct {
	ID          string   `json:"id"`
	Host        string   `json:"host"`
	Destination string   `json:"destination"`
	Source      string   `json:"source"`
	Network     string   `json:"network"`
	Type        string   `json:"type"`
	Rule        string   `json:"rule"`
	RulePayload string   `json:"rulePayload"`
	Policy      string   `json:"policy"`
	Chains      []string `json:"chains"`
	Upload      int64    `json:"upload"`
	Download    int64    `json:"download"`
	Start       int64    `json:"start"`
	Active      bool     `json:"active"`
	Process     string   `json:"process"`
}

// connectionInfo 把 TrackerInfo 转成对外连接信息。调用方须持 dashMu
// （Leave/QueryConnections 都在锁内调用），字段一次取齐；
// upload/download 是原子量，读到的就是此刻的累计。
func connectionInfo(info *TrackerInfo, active bool) Connection {
	host := dashboardHost(info)
	chains := make([]string, len(info.Chain))
	copy(chains, info.Chain)

	conn := Connection{
		ID:          info.UUID.String(),
		Host:        host,
		Rule:        info.Rule,
		RulePayload: info.RulePayload,
		Policy:      info.policy,
		Chains:      chains,
		Upload:      info.UploadTotal.Load(),
		Download:    info.DownloadTotal.Load(),
		Start:       info.Start.UnixMilli(),
		Active:      active,
	}

	if metadata := info.Metadata; metadata != nil {
		if host != "" {
			conn.Destination = net.JoinHostPort(host, strconv.Itoa(int(metadata.DstPort)))
		}
		if metadata.SrcIP.IsValid() {
			conn.Source = net.JoinHostPort(metadata.SrcIP.String(), strconv.Itoa(int(metadata.SrcPort)))
		}
		conn.Network = strings.ToLower(metadata.NetWork.String())
		conn.Type = metadata.Type.String()
		conn.Process = metadata.Process
		if conn.Process == "" {
			conn.Process = metadata.ProcessPath
		}
	}

	return conn
}

// QueryConnections 返回当前代数的活跃连接 + 最近关闭历史，按 start 倒序。
// 持 dashMu 遍历活跃连接，与 QueryDashboard 同锁序 dashMu -> 桶锁；
// 历史在锁内拷贝，排序在锁外做，不拖住 Join/Leave。空时返回空数组。
func (m *Manager) QueryConnections() []Connection {
	m.dashMu.Lock()
	gen := m.dashGen
	connections := make([]Connection, 0, len(m.dashHistory))
	connections = append(connections, m.dashHistory...)
	m.Range(func(c Tracker) bool {
		info := c.Info()
		if info == nil || !info.dashboard || info.generation != gen {
			return true
		}
		connections = append(connections, connectionInfo(info, true))
		return true
	})
	m.dashMu.Unlock()

	sort.Slice(connections, func(i, j int) bool {
		return connections[i].Start > connections[j].Start
	})

	return connections
}

// CloseConnection 按 id 关掉一条连接。Close 会触发 Leave 入历史，
// 所以不能持 dashMu 调用；这里只查表后直接关。
func (m *Manager) CloseConnection(id string) bool {
	c := m.Get(id)
	if c == nil {
		return false
	}

	_ = c.Close()

	return true
}
