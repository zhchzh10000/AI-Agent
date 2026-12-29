<template>
  <div class="container">
    <div class="formcontent">
      <el-form :model="form" ref="form" :inline="true">
        <el-form-item label="智能体名称" prop="name">
          <el-input  v-model="form.name"  placeholder="请输入" clearable></el-input>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </div>
    <div class="tableCard">
      <el-card class="box-card">
        <div class="cont"  @click="handleDia('add')"><i class="el-icon-plus"></i> 新增智能体</div>
      </el-card>
      <el-card class="box-card" v-for="(item,i) in cardList" :key="i">
        <div class="cont1">
          <div class="top">
            <div class="left">
              <img src="../../assets/images/feiji.png" alt="">
            </div>
            <div class="right">
              <p>{{ item.name }}</p>
              <el-tooltip :content="formatKnowList(item.knowList)" placement="top">
                <p class="ellipsis-text">知识库：{{ formatKnowList(item.knowList) }}</p>
              </el-tooltip>
              <el-tooltip :content="item.uniqueKey" placement="top">
                <p class="ellipsis-text">标识：{{ item.uniqueKey }}</p>
              </el-tooltip>
              <p @click="handleSwitch(item)">
                <img v-if="item.status=='close'" src="../../assets/images/未发布.png" alt="">
                <img v-else src="../../assets/images/发布.png" alt="">
              </p>
              <p>
                <el-popconfirm title="确定删除吗？" @confirm="delList(item.id)">
                  <i slot="reference" class="el-icon-delete"></i>
                </el-popconfirm>
              </p>
            </div>
          </div>
          <div class="bottom">
            <el-button type="text" :disabled="item.status=='close'?true:false" @click="handleLook(item.url)">访 问</el-button>
            <span> | </span>
            <el-button type="text" @click="handleDia('edit',item)">编 辑</el-button>
          </div>
        </div>
      </el-card>
    </div>
    <div class="pagination">
      <el-pagination background layout="prev, pager, next" :total="total" :current-page="this.form.pageNum" @size-change="handleSizes" @current-change="handleCurrent"></el-pagination>
    </div>
    <!--  -->
    <el-dialog :title="'智能体'+title" :visible.sync="dialogVisible" width="30%" :before-close="resetForm">
      <el-form :model="ruleForm" :rules="rules" ref="ruleForm" label-width="100px" class="demo-ruleForm">
        <el-form-item label="智能体名称" prop="name">
          <el-input v-model="ruleForm.name" placeholder="请输入" clearable maxlength="50" show-word-limit></el-input>
        </el-form-item>
        <el-form-item label="唯一标识" prop="uniqueKey">
          <el-input v-model="ruleForm.uniqueKey" disabled></el-input>
        </el-form-item>
        <el-form-item label="绑定知识库" prop="knowIds">
          <el-select v-model="ruleForm.knowIds" multiple  placeholder="请选择" clearable>
            <el-option v-for="item in list" :label="item.name" :value="item.id"></el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input type="textarea" :rows="5" v-model="ruleForm.description" clearable maxlength="100" show-word-limit></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="resetForm">取 消</el-button>
        <el-button type="primary" @click="submitForm('ruleForm')">提 交</el-button>
      </span>
    </el-dialog>
    <!--  -->
    <el-dialog title="发布" :visible.sync="diaSwitch" width="25%" :before-close="resetFaBu">
      <el-form :model="faBu" :rules="rules" ref="faBu" label-width="80px" class="demo-ruleForm">
        <el-form-item label="发布地址" prop="url">
          <el-input v-model="faBu.url" placeholder="请输入" clearable></el-input>
        </el-form-item>
      </el-form>
      <span slot="footer" class="dialog-footer">
        <el-button @click="resetFaBu">取 消</el-button>
        <el-button type="primary" @click="submitFaBu">确 定</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import {list,list_agent,add_agent,del_agent,edit_agent } from '@/api/knowledgeBaseManagement'

export default {
  name: 'agentManagement',
  data() {
    return {
      form:{
        name: '',
        pageNum: 1,
        pageSize: 10
      },
      cardList: [],
      list:[],
      total:0,
      dialogVisible: false,
      title:'',
      ruleForm: {
        name: '',
        knowIds: [],
        uniqueKey:'',
        description:'',
      },
      rules: {
        name: [
          { required: true, message: '请输入', trigger: 'blur' },
          { max: 50, message: '智能体名称不能超过50个字符', trigger: 'blur' }
        ],
        knowIds: [
          { required: true, message: '请选择', trigger: 'change' }
        ],
        uniqueKey: [
          { required: true, message: '请输入', trigger: 'blur' }
        ],
        description: [
          { max: 100, message: '描述不能超过100个字符', trigger: 'blur' }
        ]
      },
      diaSwitch:false,
      faBu:{
        url:'',
        id:'',
        status:''
      }
    }
  },
  created(){
    this.handleQuery()
    list().then(res => {
      if(res&&res.code==200){
        this.list = res.rows
      }else{
        this.$message.error(res.msg)
      }
    })
  },
  methods: {
    handleQuery(){
      list_agent(this.form).then(res => {
        if(res&&res.code==200){
          this.cardList = res.rows
          this.total = Number(res.total)
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    resetQuery(){
      this.form = {
        name: '',
        pageNum: 1,
        pageSize: 10
      };
      this.handleQuery()
    },
    handleDia(type,val){
      const uuid = this.generateUUID()
      this.ruleForm.uniqueKey = uuid
      type=='add'?this.title='新增' : this.title='编辑'
      this.dialogVisible = true
      if(val){
        this.ruleForm.name = val.name
        this.ruleForm.knowIds = val.knowIds.split(",").map(id => Number(id));
        this.ruleForm.uniqueKey = val.uniqueKey
        this.ruleForm.description = val.description
        this.ruleForm.id = val.id
      }
    },
    submitForm(formName) {
      this.$refs[formName].validate((valid) => {
        if (valid) {
          const apiCall = this.title === '新增' ? add_agent : edit_agent
          this.ruleForm.knowIds = this.ruleForm.knowIds.toString()
          apiCall(this.ruleForm).then(res => {
            if (res && res.code === 200) {
              this.$message.success(res.msg)
              this.handleQuery()
              this.dialogVisible = false
            } else {
              this.$message.error(res.msg)
            }
          })
        } else {
          return false;
        }
      });
    },
    resetForm() {
      this.ruleForm =  {
        name: '',
        knowIds: [],
        uniqueKey:'',
        description:'',
      },
      this.dialogVisible = false
    },
    handleCurrent(val) {
      this.form.pageNum = val;
      this.handleQuery()
    },
    handleSizes(val) {
      this.form.pageSize = val;
      this.handleQuery()
    },
    delList(id){
      del_agent(id).then(res => { 
        if(res&&res.code == 200){
          this.$message.success(res.msg)
          this.handleQuery()
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    handleLook(url){
      window.open(url, '_blank');
    },
    formatKnowList(knowList) {
      if (!knowList || !Array.isArray(knowList) || knowList.length === 0) {
        return '无'
      }
      return knowList.map(item => item.name).join(', ')
    },
    handleSwitch(item){
      if(item.status !=='close'){
        this.faBu.id = item.id
        this.faBu.status = item.status=='close'?'open':'close'
        this.submitFaBu()
      }else{
        this.diaSwitch = true
        this.faBu.id = item.id
        this.faBu.status = item.status=='close'?'open':'close'
      }
    },
    resetFaBu(){
      this.faBu =  {
        url: '',
        id:'',
        status:''
      },
      this.diaSwitch = false
    },
    submitFaBu(){
      edit_agent(this.faBu).then(res=>{
        if(res&&res.code == 200){
          this.$message.success(res.msg)
          this.resetFaBu()
          this.handleQuery()
        }
      })
    },
    generateUUID() {
      // 如果浏览器支持 crypto.randomUUID
      if (crypto && crypto.randomUUID) {
        return crypto.randomUUID()
      }
      // 降级方案
      return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function(c) {
        const r = Math.random() * 16 | 0
        const v = c == 'x' ? r : (r & 0x3 | 0x8)
        return v.toString(16)
      })
    },
  }
}
</script>

<style lang="scss" scoped>
.container {
  height: calc(100vh - 90px);
  padding: 20px;
  background: #fff;
  margin: 20px;
  position: relative;
  .tableCard{
    width: 100%;
    display: flex;
    flex-wrap: wrap;
    align-content: flex-start;
    height: calc(100vh - 200px);
    overflow-y: auto; 
    .box-card{
      width: 380px;
      height: 200px;
      position: relative;
      margin-right: 40px;
      margin-bottom: 30px;
      .cont{
        width: 100%;
        height: 200px;
        text-align: center;
        line-height: 200px;
        cursor: pointer;
        color: rgb(24,144,255);
        border-color:#a4c0f8 !important ;
      }
      .cont1{
        width: 100%;
        height: 100%;
        .top{
          padding: 20px 10px;
          height: 150px;
          border-bottom: 1px solid rgb(223,223,223);
          display: flex;
          .left{
            width: 30%;
            text-align: center;
            margin-top: 10px;
            img{
              width: 60px;
              height: 60px;
            }
          }
          .ellipsis-text {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
            max-width: 100%;
            cursor: pointer;
            width: 250px; 
          }
          .right{
            flex: 1;
            p:nth-child(2),
            p:nth-child(3){
              font-size: 14px;
              color: #999;
              white-space: nowrap;
              overflow: hidden;
              text-overflow: ellipsis;
              max-width: 100%;
            }
            p:nth-child(4){
              position: absolute;
              right: 27px;
              top: -7px;
              font-size: 14px;
              color: #999;
              cursor: pointer;
              &:hover {
                transform: scale(1.1);
              }
              img{
                width: 30px;
                height: 30px;
              }
            }
            p:nth-child(5){
              position: absolute;
              right: 10px;
              top: 0px;
              font-size: 14px;
              color: #999;
              cursor: pointer;
              &:hover {
                transform: scale(1.1);
              }
            }
          }
        }
        .bottom{
          display: flex;
          justify-content: space-evenly;
          height: 50px;
          span{
            line-height: 50px;
            color:#ccc
          }
        }
      }
    }
  }
  .pagination{
    position: absolute;
    bottom: 20px;
    text-align: center;
    width: 100%;
  }
}
.el-select{
  width: 100%;
}
::v-deep .el-card__body{
  padding: 0;
}
</style>
