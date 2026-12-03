# ES 8.15.3 + IK 8.15.3：版本必须完全一致，否则插件启动会报 version mismatch
FROM docker.elastic.co/elasticsearch/elasticsearch:8.15.3

# IK 官方发布站（get.infini.cloud 在部分网络不可达，release.infinilabs.com 是同一发布源）
RUN bin/elasticsearch-plugin install --batch \
    https://release.infinilabs.com/analysis-ik/stable/elasticsearch-analysis-ik-8.15.3.zip

# 单节点开发环境关闭安全认证；生产环境请改为启用 TLS + 账号密码
