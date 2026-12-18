<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElButton } from 'element-plus'
import { goodsApi, type ActiveStatus, type GoodsDraft, type GoodsRow } from '../api/operations'
import { integerIn, useOperationsPage, validId } from '../use-operations-page'
import OperationsList from '../components/OperationsList.vue'
import OperationsDialog from '../components/OperationsDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const labels = ['已下架', '已上架']
const { filters, page, result, loading, listError, feedback, busy, writeError, load, search, clear, write } =
  useOperationsPage(goodsApi.page, { keyword: '', status: '' })
const initial: GoodsDraft = { name: '', costPoints: 100, couponId: '', stock: 0, status: 0 }
const form = reactive({ ...initial })
const dialog = ref<{ mode: 'create' } | { mode: 'stock' | 'status'; row: GoodsRow }>()
const formError = ref('')
const newStock = ref(0)
const remaining = (row: GoodsRow) => Math.max(row.stock - row.exchangedNum, 0)

function open(mode: 'create' | 'stock' | 'status', row?: GoodsRow) {
  formError.value = writeError.value = ''
  if (mode === 'create') {
    Object.assign(form, initial)
    dialog.value = { mode }
  } else if (row) {
    newStock.value = row.stock
    dialog.value = { mode, row }
  }
}
function close() { dialog.value = undefined }

function submit() {
  const current = dialog.value
  if (!current) return
  writeError.value = formError.value = ''
  if (current.mode === 'create') {
    const data = { ...form, name: form.name.trim(), couponId: form.couponId.trim() }
    if (!data.name || data.name.length > 100) formError.value = '请输入商品名称，最多 100 个字符。'
    else if (!validId(data.couponId)) formError.value = '请输入有效的券模板 ID。'
    else if (!integerIn(data.costPoints, 1, 100000)) formError.value = '兑换积分须为 1 至 100000 的整数。'
    else if (!integerIn(data.stock, 0, 100000)) formError.value = '库存须为 0 至 100000 的整数。'
    if (formError.value) return
    void write(async (token) => {
      const saved = await goodsApi.create(token, data)
      return '已新增积分商品「' + saved.name + '」。'
    }, close, 1)
    return
  }

  const { row, mode } = current
  if (mode === 'stock' && !integerIn(newStock.value, row.exchangedNum, 100000)) {
    formError.value = '总库存须为整数，不能小于已兑换数 ' + row.exchangedNum + '，且不能超过 100000。'
    return
  }
  const status = row.status ? 0 : 1
  const data = { id: row.id, ...(mode === 'stock' ? { stock: newStock.value } : { status: status as ActiveStatus }) }
  void write(async (token) => {
    await goodsApi.update(token, data)
    return '「' + row.name + '」' + (mode === 'stock' ? '的库存已更新。' : labels[status] + '。')
  }, close)
}
</script>

<template>
  <OperationsList title="积分商品管理" :loading="loading" :error="listError" :empty="result?.records.length === 0"
    :page="page" :pages="result?.pages" :total="result?.total" @search="search" @clear="clear" @load="load">
    <template #header><ElButton class="action action--primary" @click="open('create')">新增商品</ElButton></template>
    <template #filters>
      <label class="operation-keyword">关键词<input v-model="filters.keyword" type="search" maxlength="100" placeholder="商品名称" /></label>
      <label>上架状态<select v-model="filters.status">
        <option value="">全部状态</option><option value="1">已上架</option><option value="0">已下架</option>
      </select></label>
    </template>
    <template #feedback>
      <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
      <p v-if="writeError && !dialog" class="notice" role="alert">{{ writeError }}</p>
    </template>
    <thead><tr>
      <th scope="col">商品 ID</th><th scope="col">商品名称</th><th scope="col">兑换所需积分</th>
      <th scope="col">剩余库存</th><th scope="col">上架状态</th><th scope="col">操作</th>
    </tr></thead>
    <tbody>
      <tr v-for="row in result?.records" :key="row.id">
        <td class="operation-id">{{ row.id }}</td>
        <td><strong>{{ row.name }}</strong><small>{{ row.couponName || '券模板 ' + (row.couponId ?? '—') }}</small></td>
        <td>{{ row.costPoints }} 积分</td>
        <td>{{ remaining(row) }} 件<small>总量 {{ row.stock }} · 已兑 {{ row.exchangedNum }}</small></td>
        <td><StatusBadge :tone="row.status ? 'good' : 'neutral'">{{ labels[row.status] }}</StatusBadge><small v-if="remaining(row) === 0">库存为零</small></td>
        <td class="operation-actions"><div class="governance-actions">
          <ElButton class="action" @click="open('stock', row)">调整库存</ElButton>
          <ElButton class="action" @click="open('status', row)">{{ row.status ? '下架' : '上架' }}</ElButton>
        </div></td>
      </tr>
    </tbody>
    <template #footer>
      <OperationsDialog v-if="dialog" :title="dialog.mode === 'create' ? '新增积分商品' : dialog.mode === 'stock' ? '确认调整总库存' : dialog.row.status ? '确认下架' : '确认上架'"
        :submit-label="dialog.mode === 'create' ? '创建商品' : '确认变更'" :busy="busy" :error="formError || writeError" @submit="submit" @close="close">
        <template v-if="dialog.mode === 'create'">
          <label class="wide">商品名称<input v-model="form.name" maxlength="100" :disabled="busy" /></label>
          <label class="wide">发放中的券模板 ID<input v-model="form.couponId" maxlength="19" inputmode="numeric" placeholder="优惠券运营列表中的模板 ID" :disabled="busy" /></label>
          <label>兑换所需积分<input v-model.number="form.costPoints" type="number" min="1" max="100000" :disabled="busy" /></label>
          <label>总库存<input v-model.number="form.stock" type="number" min="0" max="100000" :disabled="busy" /></label>
          <label>初始上架状态<select v-model.number="form.status" :disabled="busy"><option :value="0">已下架</option><option :value="1">已上架</option></select></label>
        </template>
        <template v-else>
          <p class="wide"><strong>{{ dialog.row.name }}</strong> · ID {{ dialog.row.id }}</p>
          <template v-if="dialog.mode === 'stock'">
            <p class="wide">当前总量 {{ dialog.row.stock }} 件，已兑换 {{ dialog.row.exchangedNum }} 件，剩余 {{ remaining(dialog.row) }} 件。</p>
            <label class="wide">调整后总库存<input v-model.number="newStock" type="number" :min="dialog.row.exchangedNum" max="100000" :disabled="busy" /></label>
          </template>
          <p v-else class="wide editor-note">{{ dialog.row.status ? '下架后商品从会员端积分商城移除，已完成兑换保留。' : '上架后会员可在积分商城查看，兑换需满足库存、积分和券模板条件。' }}</p>
        </template>
      </OperationsDialog>
    </template>
  </OperationsList>
</template>
